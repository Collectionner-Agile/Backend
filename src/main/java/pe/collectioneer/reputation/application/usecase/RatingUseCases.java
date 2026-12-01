package pe.collectioneer.reputation.application.usecase;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.reputation.application.dto.CreateRatingRequest;
import pe.collectioneer.reputation.application.dto.RatingEligibilityResponse;
import pe.collectioneer.reputation.application.dto.RatingResponse;
import pe.collectioneer.reputation.application.dto.ReputationResponse;
import pe.collectioneer.reputation.application.dto.UpdateRatingRequest;
import pe.collectioneer.reputation.domain.model.RatedOperation;
import pe.collectioneer.reputation.domain.model.RatedOperationType;
import pe.collectioneer.reputation.domain.model.Rating;
import pe.collectioneer.reputation.domain.model.ReputationSummary;
import pe.collectioneer.reputation.domain.repository.RatingRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.RatingReceived;
import pe.collectioneer.shared.domain.ResourceConflictException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.time.Instant;
import java.util.Optional;

/** HU09: rating the counterpart of a finished operation, and reading someone's reputation. */
@Service
public class RatingUseCases {

    static final int MAX_LISTED = 20;
    private static final String NOT_ELIGIBLE = "RATING_NOT_ELIGIBLE";
    private static final String DUPLICATE = "RATING_DUPLICATE";

    private final RatingRepositoryPort ratings;
    private final RatedOperations operations;
    private final RatingResponses responses;
    private final UserRepositoryPort users;
    private final ApplicationEventPublisher events;

    RatingUseCases(RatingRepositoryPort ratings, RatedOperations operations, RatingResponses responses,
                   UserRepositoryPort users, ApplicationEventPublisher events) {
        this.ratings = ratings;
        this.operations = operations;
        this.responses = responses;
        this.users = users;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public RatingEligibilityResponse eligibility(String operationType, Long operationId) {
        Long userId = SecurityUtils.getRequiredCurrentUserId();
        RatedOperationType type = RatedOperationType.fromApiName(operationType);
        RatedOperation operation = operations.forParticipant(type, operationId, userId);
        Long counterpart = operation.counterpartOf(userId);
        String counterpartName = counterpart == null ? null : responses.name(counterpart);
        Optional<Rating> given = ratings.findByOperationAndRater(type, operationId, userId);
        String reason = given.isPresent() ? DUPLICATE
                : operation.completed() && counterpart != null ? null : NOT_ELIGIBLE;
        return new RatingEligibilityResponse(reason == null, reason, counterpart, counterpartName,
                given.map(responses::of).orElse(null));
    }

    @Transactional
    public RatingResponse create(CreateRatingRequest request) {
        Long userId = SecurityUtils.getRequiredCurrentUserId();
        RatedOperationType type = RatedOperationType.fromApiName(request.operationType());
        RatedOperation operation = operations.forParticipant(type, request.operationId(), userId);
        Long counterpart = operation.counterpartOf(userId);
        if (!operation.completed() || counterpart == null) {
            throw new BusinessRuleValidationException(
                    "Solo se puede calificar una venta completada o un intercambio aceptado.", NOT_ELIGIBLE);
        }
        if (ratings.findByOperationAndRater(type, operation.id(), userId).isPresent()) {
            throw new ResourceConflictException("Ya calificaste esta operación.", DUPLICATE);
        }
        Rating saved = ratings.save(Rating.create(type, operation.id(), userId, counterpart, request.score(),
                request.comment(), Instant.now()));
        events.publishEvent(new RatingReceived(saved.getId(), userId, counterpart, saved.getScore()));
        return responses.of(saved);
    }

    @Transactional
    public RatingResponse update(Long ratingId, UpdateRatingRequest request) {
        Long userId = SecurityUtils.getRequiredCurrentUserId();
        Rating rating = ratings.findById(ratingId)
                .orElseThrow(() -> new EntityNotFoundException("Calificación", ratingId));
        rating.edit(userId, request.score(), request.comment(), Instant.now());
        return responses.of(ratings.save(rating));
    }

    /** Public: part of the person's profile. */
    @Transactional(readOnly = true)
    public ReputationResponse reputation(Long userId) {
        if (users.findById(userId).isEmpty()) {
            throw new EntityNotFoundException("Usuario", userId);
        }
        ReputationSummary summary = ratings.summaryOf(userId);
        return new ReputationResponse(userId, summary.average(), summary.count(),
                responses.of(ratings.findNewestReceived(userId, MAX_LISTED)));
    }
}
