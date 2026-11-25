package pe.collectioneer.catalog.domain.model;

import java.util.List;

/**
 * Filters of the catalogue search. Every field is optional.
 *
 * @param terms      accent-free lower-case words that must all appear in the piece's search text
 * @param categoryId taxonomy category (V11)
 * @param category   free-text category, for pieces not mapped to the taxonomy
 * @param ownerId    only this collector's pieces
 * @param sort       recent (default), value_desc, value_asc or name
 */
public record CollectibleQuery(List<String> terms, Long categoryId, String category, Long ownerId, String sort) {

    public CollectibleQuery {
        terms = terms == null ? List.of() : List.copyOf(terms);
        sort = sort == null || sort.isBlank() ? "recent" : sort;
    }
}
