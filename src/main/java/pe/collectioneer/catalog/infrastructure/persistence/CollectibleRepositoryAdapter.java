package pe.collectioneer.catalog.infrastructure.persistence;

import org.springframework.stereotype.Component;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.model.MediaAsset;
import pe.collectioneer.catalog.domain.model.RatingStats;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Component
public class CollectibleRepositoryAdapter implements CollectibleRepositoryPort {

    private final SpringDataCollectibleRepository springDataRepo;
    private final SpringDataMediaAssetRepository mediaRepo;

    public CollectibleRepositoryAdapter(
            SpringDataCollectibleRepository springDataRepo,
            SpringDataMediaAssetRepository mediaRepo) {
        this.springDataRepo = springDataRepo;
        this.mediaRepo = mediaRepo;
    }

    @Override
    public CollectibleItem save(CollectibleItem collectible) {
        CollectibleJpaEntity entity = toEntity(collectible);
        CollectibleJpaEntity saved = springDataRepo.save(entity);
        return toDomain(saved);
    }

    @Override
    public Optional<CollectibleItem> findById(Long id) {
        return springDataRepo.findById(id).map(this::toDomain);
    }

    @Override
    public List<CollectibleItem> findAll() {
        return springDataRepo.findAll().stream().map(this::toDomain).toList();
    }

    @Override
    public List<CollectibleItem> findByCategory(String category) {
        return springDataRepo.findByCategoryIgnoreCase(category).stream().map(this::toDomain).toList();
    }

    @Override
    public List<CollectibleItem> findByOwnerId(Long ownerId) {
        return springDataRepo.findByOwnerId(ownerId).stream().map(this::toDomain).toList();
    }

    @Override
    public List<CollectibleItem> findByCommunityId(Long communityId) {
        return springDataRepo.findByCommunityId(communityId).stream().map(this::toDomain).toList();
    }

    @Override
    public List<CollectibleItem> searchByNameOrDescription(String query) {
        return springDataRepo.searchByNameOrDescription(query).stream().map(this::toDomain).toList();
    }

    @Override
    public void deleteById(Long id) {
        springDataRepo.deleteById(id);
    }

    private CollectibleJpaEntity toEntity(CollectibleItem domain) {
        return new CollectibleJpaEntity(
                domain.getId(),
                domain.getOwnerId(),
                domain.getCommunityId(),
                domain.getName(),
                domain.getDescription(),
                domain.getValue(),
                domain.getCategory(),
                domain.getEraYear(),
                domain.getConditionEstimated(),
                domain.getPrimaryImageUrl(),
                domain.isLinkedToProcess(),
                domain.getActiveAuctionId(),
                BigDecimal.valueOf(domain.getRatingStats().averageRating()),
                domain.getRatingStats().totalReviews(),
                domain.getCreatedAt(),
                domain.getUpdatedAt()
        );
    }

    private CollectibleItem toDomain(CollectibleJpaEntity entity) {
        List<MediaAsset> assets = mediaRepo.findByCollectibleId(entity.getId()).stream()
                .map(m -> new MediaAsset(
                        m.getId(),
                        m.getCollectibleId(),
                        m.getUploaderId(),
                        m.getMediaName(),
                        m.getMediaUrl(),
                        m.getContentType(),
                        m.getCreatedAt()
                ))
                .toList();

        RatingStats stats = new RatingStats(
                entity.getRating() != null ? entity.getRating().doubleValue() : 5.0,
                entity.getReviewCount()
        );

        return new CollectibleItem(
                entity.getId(),
                entity.getOwnerId(),
                entity.getCommunityId(),
                entity.getName(),
                entity.getDescription(),
                entity.getValue(),
                entity.getCategory(),
                entity.getEraYear(),
                entity.getConditionEstimated(),
                entity.getPrimaryImageUrl(),
                entity.isLinkedToProcess(),
                entity.getActiveAuctionId(),
                stats,
                new ArrayList<>(),
                assets,
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
