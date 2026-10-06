package pe.collectioneer.social.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataReviewRepository extends JpaRepository<ReviewJpaEntity, Long> {
    List<ReviewJpaEntity> findByCollectibleIdOrderByCreatedAtDesc(Long collectibleId);
    Optional<ReviewJpaEntity> findByCollectibleIdAndReviewerId(Long collectibleId, Long reviewerId);
}
