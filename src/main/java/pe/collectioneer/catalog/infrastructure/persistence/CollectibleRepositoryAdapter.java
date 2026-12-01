package pe.collectioneer.catalog.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.springframework.stereotype.Component;
import pe.collectioneer.catalog.domain.model.AiCondition;
import pe.collectioneer.catalog.domain.model.Category;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.model.MediaAsset;
import pe.collectioneer.catalog.domain.model.RatingStats;
import pe.collectioneer.catalog.domain.repository.CategoryRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.shared.domain.ConditionGrade;
import pe.collectioneer.shared.domain.PriceEstimate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class CollectibleRepositoryAdapter implements CollectibleRepositoryPort {

    /** More terms make the query slower without improving the shortlist. */
    private static final int MAX_SEARCH_TERMS = 16;

    private final SpringDataCollectibleRepository springDataRepo;
    private final SpringDataMediaAssetRepository mediaRepo;
    private final CategoryRepositoryPort categories;

    @PersistenceContext
    private EntityManager entityManager;

    public CollectibleRepositoryAdapter(
            SpringDataCollectibleRepository springDataRepo,
            SpringDataMediaAssetRepository mediaRepo,
            CategoryRepositoryPort categories) {
        this.springDataRepo = springDataRepo;
        this.mediaRepo = mediaRepo;
        this.categories = categories;
    }

    @Override
    public CollectibleItem save(CollectibleItem collectible) {
        CollectibleJpaEntity entity = toEntity(collectible);
        // The free-text category stays as typed; the taxonomy link follows it on every save.
        entity.setCategoryId(categories.resolver().resolve(collectible.getCategory()).map(Category::id).orElse(null));
        CollectibleJpaEntity saved = springDataRepo.save(entity);
        return toDomain(saved);
    }

    @Override
    public Optional<CollectibleItem> findById(Long id) {
        return springDataRepo.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<CollectibleItem> findByIdForUpdate(Long id) {
        return Optional.ofNullable(entityManager.find(CollectibleJpaEntity.class, id, LockModeType.PESSIMISTIC_WRITE))
                .map(this::toDomain);
    }

    @Override
    public List<String> findDistinctCategories() {
        return springDataRepo.findDistinctCategories().stream()
                .map(String::trim)
                .filter(category -> !category.isEmpty())
                .distinct()
                .sorted()
                .toList();
    }

    @Override
    public List<CollectibleItem> findSearchCandidates(Collection<String> tokens, int limit) {
        // Tokens come from SearchText-style normalisation; anything else is dropped, so no LIKE
        // wildcard or quote can reach the query even though every value is bound anyway.
        List<String> terms = tokens.stream()
                .filter(token -> token != null && token.matches("[a-z0-9]+"))
                .distinct()
                .limit(MAX_SEARCH_TERMS)
                .toList();
        if (terms.isEmpty() || limit <= 0) return List.of();

        StringBuilder where = new StringBuilder();
        StringBuilder hits = new StringBuilder();
        for (int i = 0; i < terms.size(); i++) {
            if (i > 0) {
                where.append(" OR ");
                hits.append(" + ");
            }
            where.append("search_text LIKE :t").append(i);
            hits.append("CASE WHEN search_text LIKE :t").append(i).append(" THEN 1 ELSE 0 END");
        }
        Query query = entityManager.createNativeQuery(
                "SELECT id FROM collectibles WHERE " + where + " ORDER BY (" + hits + ") DESC, id ASC");
        for (int i = 0; i < terms.size(); i++) {
            query.setParameter("t" + i, "%" + terms.get(i) + "%");
        }
        query.setMaxResults(limit);
        List<Long> ids = ((List<?>) query.getResultList()).stream()
                .map(id -> ((Number) id).longValue())
                .toList();
        return findByIds(ids);
    }

    @Override
    public pe.collectioneer.shared.domain.PageResult<CollectibleItem> search(
            pe.collectioneer.catalog.domain.model.CollectibleQuery query, int page, int size) {
        StringBuilder jpql = new StringBuilder("SELECT c FROM CollectibleJpaEntity c WHERE 1 = 1");
        // Words come normalised; anything but [a-z0-9] is dropped so no LIKE wildcard gets in.
        List<String> terms = query.terms().stream()
                .filter(term -> term != null && term.matches("[a-z0-9]+"))
                .distinct()
                .limit(MAX_SEARCH_TERMS)
                .toList();
        for (int i = 0; i < terms.size(); i++) jpql.append(" AND c.searchText LIKE :t").append(i);
        if (query.categoryId() != null) jpql.append(" AND c.categoryId = :categoryId");
        else if (query.category() != null && !query.category().isBlank()) jpql.append(" AND LOWER(c.category) = LOWER(:category)");
        if (query.ownerId() != null) jpql.append(" AND c.ownerId = :ownerId");
        jpql.append(switch (query.sort()) {
            case "value_desc" -> " ORDER BY c.value DESC, c.id DESC";
            case "value_asc" -> " ORDER BY c.value ASC, c.id ASC";
            case "name" -> " ORDER BY LOWER(c.name) ASC, c.id ASC";
            default -> " ORDER BY c.createdAt DESC, c.id DESC";
        });
        var typed = entityManager.createQuery(jpql.toString(), CollectibleJpaEntity.class);
        for (int i = 0; i < terms.size(); i++) typed.setParameter("t" + i, "%" + terms.get(i) + "%");
        if (query.categoryId() != null) typed.setParameter("categoryId", query.categoryId());
        else if (query.category() != null && !query.category().isBlank()) typed.setParameter("category", query.category().trim());
        if (query.ownerId() != null) typed.setParameter("ownerId", query.ownerId());
        // One extra row tells whether there is a next page without counting.
        List<CollectibleJpaEntity> rows = typed.setFirstResult(page * size).setMaxResults(size + 1).getResultList();
        boolean hasNext = rows.size() > size;
        List<CollectibleItem> items = rows.stream().limit(size).map(entity -> toDomain(entity, List.of())).toList();
        return new pe.collectioneer.shared.domain.PageResult<>(items, page, size, hasNext);
    }

    @Override
    public List<pe.collectioneer.catalog.domain.model.CategoryStats> categoryStats(Long ownerId) {
        var query = entityManager.createQuery("SELECT c.categoryId, COUNT(c), COALESCE(SUM(c.value), 0) "
                + "FROM CollectibleJpaEntity c" + (ownerId == null ? "" : " WHERE c.ownerId = :ownerId")
                + " GROUP BY c.categoryId", Object[].class);
        if (ownerId != null) query.setParameter("ownerId", ownerId);
        return query.getResultList().stream()
                .map(row -> new pe.collectioneer.catalog.domain.model.CategoryStats(
                        (Long) row[0], ((Number) row[1]).longValue(), new java.math.BigDecimal(row[2].toString())))
                .toList();
    }

    @Override
    public List<CollectibleItem> findByIds(Collection<Long> ids) {
        if (ids.isEmpty()) return List.of();

        Map<Long, CollectibleJpaEntity> byId = springDataRepo.findAllById(ids).stream()
                .collect(Collectors.toMap(CollectibleJpaEntity::getId, Function.identity()));
        return ids.stream()
                .map(byId::get)
                .filter(entity -> entity != null)
                .map(entity -> toDomain(entity, List.of()))
                .toList();
    }

    @Override
    public Map<Long, String> findCategorySlugs(Collection<Long> collectibleIds) {
        if (collectibleIds.isEmpty()) return Map.of();
        Map<Long, String> slugs = new java.util.HashMap<>();
        for (Object[] row : springDataRepo.findCategorySlugs(collectibleIds)) {
            slugs.put(((Number) row[0]).longValue(), (String) row[1]);
        }
        return slugs;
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
        CollectibleJpaEntity entity = newEntity(domain);
        entity.setActiveSaleId(domain.getActiveSaleId());
        entity.setActiveExchangeId(domain.getActiveExchangeId());
        AiCondition condition = domain.getAiCondition();
        if (condition != null) {
            entity.setAiCondition(condition.grade().score(), condition.assessedAt());
            if (condition.price() != null) entity.setAiPrice(condition.price().min(), condition.price().max());
        }
        return entity;
    }

    private CollectibleJpaEntity newEntity(CollectibleItem domain) {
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
        return toDomain(entity, loadMedia(entity.getId()));
    }

    private List<MediaAsset> loadMedia(Long collectibleId) {
        return mediaRepo.findByCollectibleId(collectibleId).stream()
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
    }

    private CollectibleItem toDomain(CollectibleJpaEntity entity, List<MediaAsset> assets) {
        RatingStats stats = new RatingStats(
                entity.getRating() != null ? entity.getRating().doubleValue() : 5.0,
                entity.getReviewCount()
        );

        CollectibleItem item = new CollectibleItem(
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
        item.restoreActiveSaleId(entity.getActiveSaleId());
        item.restoreActiveExchangeId(entity.getActiveExchangeId());
        if (entity.getAiConditionScore() != null) {
            item.attachAiCondition(new AiCondition(
                    ConditionGrade.of(entity.getAiConditionScore()), entity.getAiConditionAssessedAt(),
                    PriceEstimate.stored(entity.getAiPriceMin(), entity.getAiPriceMax())));
        }
        return item;
    }
}
