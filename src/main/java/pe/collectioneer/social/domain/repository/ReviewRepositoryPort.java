package pe.collectioneer.social.domain.repository;

import pe.collectioneer.social.domain.model.Review;

import java.util.List;
import java.util.Optional;

public interface ReviewRepositoryPort {
    Review save(Review review);
    List<Review> findByCollectibleId(Long collectibleId);
    Optional<Review> findById(Long id);
    Optional<Review> findByCollectibleIdAndReviewerId(Long collectibleId, Long reviewerId);
    void deleteById(Long id);
}
