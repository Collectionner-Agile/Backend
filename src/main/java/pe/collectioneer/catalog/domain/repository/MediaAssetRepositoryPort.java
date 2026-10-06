package pe.collectioneer.catalog.domain.repository;

import pe.collectioneer.catalog.domain.model.MediaAsset;

import java.util.List;

public interface MediaAssetRepositoryPort {
    MediaAsset save(MediaAsset mediaAsset);
    List<MediaAsset> findByCollectibleId(Long collectibleId);
}
