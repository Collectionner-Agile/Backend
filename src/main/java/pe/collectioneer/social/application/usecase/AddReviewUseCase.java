package pe.collectioneer.social.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.ResourceConflictException;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;
import pe.collectioneer.social.application.dto.CreateReviewRequest;
import pe.collectioneer.social.application.dto.ReviewResponse;
import pe.collectioneer.social.domain.model.Review;
import pe.collectioneer.social.domain.repository.ReviewRepositoryPort;

@Service
public class AddReviewUseCase {

    private final ReviewRepositoryPort reviewRepository;
    private final CollectibleRepositoryPort collectibleRepository;
    private final UserRepositoryPort userRepository;

    public AddReviewUseCase(
            ReviewRepositoryPort reviewRepository,
            CollectibleRepositoryPort collectibleRepository,
            UserRepositoryPort userRepository) {
        this.reviewRepository = reviewRepository;
        this.collectibleRepository = collectibleRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public ReviewResponse execute(CreateReviewRequest request, Long reviewerId) {
        Long effectiveReviewerId = SecurityUtils.getRequiredCurrentUserId();
        if ((reviewerId != null && !reviewerId.equals(effectiveReviewerId))
                || (request.reviewerId() != null && !request.reviewerId().equals(effectiveReviewerId))) {
            throw new UnauthorizedOperationException("No puedes publicar una reseña en nombre de otra persona.");
        }

        CollectibleItem collectible = collectibleRepository.findByIdForUpdate(request.collectibleId())
                .orElseThrow(() -> new EntityNotFoundException("CollectibleItem", request.collectibleId()));

        reviewRepository.findByCollectibleIdAndReviewerId(request.collectibleId(), effectiveReviewerId)
                .ifPresent(existing -> {
                    throw new ResourceConflictException("Ya has publicado una reseña para este artículo coleccionable.");
                });

        Review review = Review.create(
                request.collectibleId(),
                effectiveReviewerId,
                request.rating(),
                request.content()
        );

        Review savedReview = reviewRepository.save(review);

        collectible.recordReview(request.rating());
        collectibleRepository.save(collectible);

        String username = userRepository.findById(effectiveReviewerId)
                .map(UserAccount::getUsername)
                .orElse("collector_" + effectiveReviewerId);

        return ReviewResponse.fromDomain(savedReview, username);
    }
}
