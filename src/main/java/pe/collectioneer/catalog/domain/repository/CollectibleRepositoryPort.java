package pe.collectioneer.catalog.domain.repository;

import pe.collectioneer.catalog.domain.model.CollectibleItem;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CollectibleRepositoryPort {
    /** Distinct, non-blank categories in use, sorted. */
    List<String> findDistinctCategories();

    /**
     * Up to {@code limit} pieces whose name, description or category contain any of the tokens
     * (accent-free, lower-case), the ones matching more tokens first. Media is not loaded.
     */
    List<CollectibleItem> findSearchCandidates(Collection<String> tokens, int limit);

    /** The pieces with these ids that exist, in the given order. Media is not loaded. */
    default List<CollectibleItem> findByIds(Collection<Long> ids) {
        return ids.stream().map(this::findById).flatMap(Optional::stream).toList();
    }

    /** Taxonomy slug of each piece that has one; pieces without a mapped category are absent. */
    java.util.Map<Long, String> findCategorySlugs(Collection<Long> collectibleIds);

    /** One page of the catalogue matching {@code query}, without photos loaded. */
    pe.collectioneer.shared.domain.PageResult<CollectibleItem> search(
            pe.collectioneer.catalog.domain.model.CollectibleQuery query, int page, int size);

    /** Pieces and estimated value per category, for everyone or one owner. */
    List<pe.collectioneer.catalog.domain.model.CategoryStats> categoryStats(Long ownerId);

    CollectibleItem save(CollectibleItem collectible);
    Optional<CollectibleItem> findById(Long id);

    /**
     * Like {@link #findById}, but locks the stored piece until the transaction ends. Use it whenever the
     * piece is read in order to change or delete it: {@link #save} writes the whole row back, so a change
     * made from an older read would undo what others did meanwhile. The next one to ask waits and then
     * reads the result. Must be the transaction's first read of the piece.
     */
    Optional<CollectibleItem> findByIdForUpdate(Long id);
    List<CollectibleItem> findAll();
    List<CollectibleItem> findByCategory(String category);
    List<CollectibleItem> findByOwnerId(Long ownerId);
    List<CollectibleItem> findByCommunityId(Long communityId);
    List<CollectibleItem> searchByNameOrDescription(String query);
    void deleteById(Long id);
}
