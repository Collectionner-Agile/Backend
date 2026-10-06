package pe.collectioneer.catalog.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SpringDataMediaAssetRepository extends JpaRepository<MediaAssetJpaEntity, Long> {
    List<MediaAssetJpaEntity> findByCollectibleId(Long collectibleId);
}
