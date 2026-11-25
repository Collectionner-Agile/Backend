package pe.collectioneer.catalog.infrastructure.persistence;

import org.springframework.stereotype.Component;
import pe.collectioneer.catalog.domain.model.MediaAsset;
import pe.collectioneer.catalog.domain.repository.MediaAssetRepositoryPort;

import java.util.List;

@Component
public class MediaAssetRepositoryAdapter implements MediaAssetRepositoryPort {

    private final SpringDataMediaAssetRepository springDataRepo;

    public MediaAssetRepositoryAdapter(SpringDataMediaAssetRepository springDataRepo) {
        this.springDataRepo = springDataRepo;
    }

    @Override
    public MediaAsset save(MediaAsset mediaAsset) {
        MediaAssetJpaEntity entity = new MediaAssetJpaEntity(
                mediaAsset.getId(),
                mediaAsset.getCollectibleId(),
                mediaAsset.getUploaderId(),
                mediaAsset.getMediaName(),
                mediaAsset.getMediaUrl(),
                mediaAsset.getContentType(),
                mediaAsset.getCreatedAt()
        );
        entity.setStorageKey(mediaAsset.getStorageKey());
        MediaAssetJpaEntity saved = springDataRepo.save(entity);
        return new MediaAsset(
                saved.getId(),
                saved.getCollectibleId(),
                saved.getUploaderId(),
                saved.getMediaName(),
                saved.getMediaUrl(),
                saved.getContentType(),
                saved.getCreatedAt(),
                saved.getStorageKey()
        );
    }

    @Override
    public List<MediaAsset> findByCollectibleId(Long collectibleId) {
        return springDataRepo.findByCollectibleId(collectibleId).stream()
                .map(e -> new MediaAsset(
                        e.getId(),
                        e.getCollectibleId(),
                        e.getUploaderId(),
                        e.getMediaName(),
                        e.getMediaUrl(),
                        e.getContentType(),
                        e.getCreatedAt(),
                        e.getStorageKey()
                ))
                .toList();
    }
}
