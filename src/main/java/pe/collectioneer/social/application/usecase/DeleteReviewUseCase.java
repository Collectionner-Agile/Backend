package pe.collectioneer.social.application.usecase;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.model.RatingStats;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;
import pe.collectioneer.social.domain.model.Review;
import pe.collectioneer.social.domain.repository.ReviewRepositoryPort;

import java.util.List;

@Service
public class DeleteReviewUseCase {

    private final ReviewRepositoryPort reviewRepository;
    private final CollectibleRepositoryPort collectibleRepository;

    public DeleteReviewUseCase(
            ReviewRepositoryPort reviewRepository,
            CollectibleRepositoryPort collectibleRepository) {
        this.reviewRepository = reviewRepository;
        this.collectibleRepository = collectibleRepository;
    }

    @Transactional
    public void execute(Long reviewId) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new EntityNotFoundException("Reseña no encontrada con ID: " + reviewId));

        if (!review.getReviewerId().equals(currentUserId)) {
            throw new AccessDeniedException("No tienes permisos para eliminar esta reseña.");
        }

        Long collectibleId = review.getCollectibleId();
        reviewRepository.deleteById(reviewId);

        // Recalculate rating stats for the collectible
        collectibleRepository.findByIdForUpdate(collectibleId).ifPresent(collectible -> {
            List<Review> remaining = reviewRepository.findByCollectibleId(collectibleId);
            if (remaining.isEmpty()) {
                collectible.setRatingStats(RatingStats.defaultNew());
            } else {
                double avg = remaining.stream().mapToInt(Review::getRating).average().orElse(5.0);
                double rounded = Math.round(avg * 100.0) / 100.0;
                collectible.setRatingStats(new RatingStats(rounded, remaining.size()));
            }
            collectibleRepository.save(collectible);
        });
    }
}
