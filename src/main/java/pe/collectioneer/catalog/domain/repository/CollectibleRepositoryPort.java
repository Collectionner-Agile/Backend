package pe.collectioneer.catalog.domain.repository;

import pe.collectioneer.catalog.domain.model.CollectibleItem;

import java.util.List;
import java.util.Optional;

public interface CollectibleRepositoryPort {
    CollectibleItem save(CollectibleItem collectible);
    Optional<CollectibleItem> findById(Long id);
    List<CollectibleItem> findAll();
    List<CollectibleItem> findByCategory(String category);
    List<CollectibleItem> findByOwnerId(Long ownerId);
    List<CollectibleItem> findByCommunityId(Long communityId);
    List<CollectibleItem> searchByNameOrDescription(String query);
    void deleteById(Long id);
}
