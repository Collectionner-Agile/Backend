package pe.collectioneer.social.infrastructure.persistence;

import org.springframework.stereotype.Component;
import pe.collectioneer.social.domain.model.Review;
import pe.collectioneer.social.domain.repository.ReviewRepositoryPort;

import java.util.List;
import java.util.Optional;

@Component
public class ReviewRepositoryAdapter implements ReviewRepositoryPort {

    private final SpringDataReviewRepository springDataRepo;

    public ReviewRepositoryAdapter(SpringDataReviewRepository springDataRepo) {
        this.springDataRepo = springDataRepo;
    }

    @Override
    public Review save(Review review) {
        ReviewJpaEntity entity = toEntity(review);
        ReviewJpaEntity saved = springDataRepo.save(entity);
        return toDomain(saved);
    }

    @Override
    public List<Review> findByCollectibleId(Long collectibleId) {
        return springDataRepo.findByCollectibleIdOrderByCreatedAtDesc(collectibleId).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public Optional<Review> findById(Long id) {
        return springDataRepo.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<Review> findByCollectibleIdAndReviewerId(Long collectibleId, Long reviewerId) {
        return springDataRepo.findByCollectibleIdAndReviewerId(collectibleId, reviewerId)
                .map(this::toDomain);
    }

    @Override
    public void deleteById(Long id) {
        springDataRepo.deleteById(id);
    }

    private ReviewJpaEntity toEntity(Review domain) {
        return new ReviewJpaEntity(
                domain.getId(),
                domain.getCollectibleId(),
                domain.getReviewerId(),
                domain.getRating(),
                domain.getContent(),
                domain.getCreatedAt(),
                domain.getUpdatedAt()
        );
    }

    private Review toDomain(ReviewJpaEntity entity) {
        return new Review(
                entity.getId(),
                entity.getCollectibleId(),
                entity.getReviewerId(),
                entity.getRating(),
                entity.getContent(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
