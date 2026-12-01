package pe.collectioneer.reputation.infrastructure.persistence;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import pe.collectioneer.reputation.domain.model.RatedOperationType;
import pe.collectioneer.reputation.domain.model.Rating;
import pe.collectioneer.reputation.domain.model.ReputationSummary;
import pe.collectioneer.reputation.domain.repository.RatingRepositoryPort;
import pe.collectioneer.shared.domain.ResourceConflictException;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Component
public class RatingRepositoryAdapter implements RatingRepositoryPort {

    private final SpringDataRatingRepository repo;

    public RatingRepositoryAdapter(SpringDataRatingRepository repo) {
        this.repo = repo;
    }

    @Override
    public Rating save(Rating rating) {
        try {
            // saveAndFlush: a second rating of the operation or a stale version fails here.
            return toDomain(repo.saveAndFlush(toEntity(rating)));
        } catch (DataIntegrityViolationException ex) {
            // The one that committed first was not visible when the use case looked.
            String cause = String.valueOf(ex.getMostSpecificCause().getMessage()).toLowerCase(Locale.ROOT);
            if (cause.contains(RatingJpaEntity.ONE_PER_OPERATION)) {
                throw new ResourceConflictException("Ya calificaste esta operación.", "RATING_DUPLICATE");
            }
            throw ex;
        }
    }

    @Override
    public Optional<Rating> findById(Long id) {
        return repo.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<Rating> findByOperationAndRater(RatedOperationType type, Long operationId, Long raterId) {
        return repo.findByOperationTypeAndOperationIdAndRaterId(type.name(), operationId, raterId).map(this::toDomain);
    }

    @Override
    public List<Rating> findNewestReceived(Long ratedId, int limit) {
        return repo.findByRatedIdOrderByCreatedAtDescIdDesc(ratedId, PageRequest.of(0, limit))
                .stream().map(this::toDomain).toList();
    }

    @Override
    public ReputationSummary summaryOf(Long ratedId) {
        Object[] row = repo.summarize(ratedId).get(0);
        return ReputationSummary.of(((Number) row[0]).longValue(), row[1] == null ? null : ((Number) row[1]).doubleValue());
    }

    private RatingJpaEntity toEntity(Rating r) {
        return new RatingJpaEntity(r.getId(), r.getOperationType().name(), r.getOperationId(), r.getRaterId(),
                r.getRatedId(), r.getScore(), r.getComment(), r.getCreatedAt(), r.getUpdatedAt(), r.getVersion());
    }

    private Rating toDomain(RatingJpaEntity e) {
        return new Rating(e.getId(), RatedOperationType.valueOf(e.getOperationType()), e.getOperationId(),
                e.getRaterId(), e.getRatedId(), e.getScore(), e.getComment(), e.getCreatedAt(), e.getUpdatedAt(),
                e.getVersion());
    }
}
