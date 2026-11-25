package pe.collectioneer.catalog.application.usecase;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.application.dto.CollectibleResponse;
import pe.collectioneer.catalog.domain.model.Category;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.model.CollectibleQuery;
import pe.collectioneer.catalog.domain.model.SearchText;
import pe.collectioneer.catalog.domain.repository.CategoryRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.catalog.domain.service.CategoryResolver;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.PageResult;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Server-side catalogue search and figures, so clients stop downloading the whole catalogue to
 * filter, page and add it up themselves.
 */
@Service
public class SearchCatalogUseCase {

    private static final Set<String> SORTS = Set.of("recent", "value_desc", "value_asc", "name");

    private final CollectibleRepositoryPort collectibles;
    private final CategoryRepositoryPort categories;
    private final UserRepositoryPort users;

    public SearchCatalogUseCase(CollectibleRepositoryPort collectibles, CategoryRepositoryPort categories,
                                UserRepositoryPort users) {
        this.collectibles = collectibles;
        this.categories = categories;
        this.users = users;
    }

    /**
     * @param text     words that must all appear (name, description, category), accents ignored
     * @param category a taxonomy slug or a free-text category
     */
    @Transactional(readOnly = true)
    public PageResult<CollectibleResponse> search(String text, String category, Long ownerId, String sort, int page, int size) {
        PageResult.bounds(page, size);
        if (sort != null && !sort.isBlank() && !SORTS.contains(sort)) {
            throw new BusinessRuleValidationException("sort debe ser recent, value_desc, value_asc o name.", "INVALID_SORT");
        }
        List<String> terms = text == null ? List.of() : Arrays.stream(SearchText.normalize(text).split("[^a-z0-9]+"))
                .filter(term -> !term.isEmpty())
                .toList();
        Long categoryId = null;
        String freeCategory = null;
        if (category != null && !category.isBlank() && !"all".equalsIgnoreCase(category.trim())) {
            CategoryResolver resolver = categories.resolver();
            categoryId = resolver.bySlug(category.trim()).or(() -> resolver.resolve(category)).map(Category::id).orElse(null);
            if (categoryId == null) freeCategory = category.trim();
        }
        PageResult<CollectibleItem> found = collectibles.search(
                new CollectibleQuery(terms, categoryId, freeCategory, ownerId, sort), page, size);
        Map<Long, String> owners = new HashMap<>();
        found.items().forEach(item -> owners.computeIfAbsent(item.getOwnerId(),
                id -> users.findById(id).map(u -> u.getUsername()).orElse("collector_" + id)));
        return found.map(item -> CollectibleResponse.fromDomain(item, owners.get(item.getOwnerId())));
    }

    public record CategoryFigure(
            String slug,
            String name,
            long pieces,
            BigDecimal value
    ) {
    }

    public record CatalogueStats(
            long pieces,
            BigDecimal value,
            @JsonProperty("categories") List<CategoryFigure> categories
    ) {
    }

    /** Pieces and estimated value in total and per category (one owner, or everyone). */
    @Transactional(readOnly = true)
    public CatalogueStats stats(Long ownerId) {
        Map<Long, Category> byId = new HashMap<>();
        categories.findAll().forEach(c -> byId.put(c.id(), c));
        var locale = LocaleContextHolder.getLocale();
        List<CategoryFigure> figures = collectibles.categoryStats(ownerId).stream()
                .map(stat -> {
                    Category category = stat.categoryId() == null ? null : byId.get(stat.categoryId());
                    return new CategoryFigure(category == null ? null : category.slug(),
                            category == null ? "Otras" : category.name(locale), stat.pieces(), stat.value());
                })
                .sorted(Comparator.comparingLong(CategoryFigure::pieces).reversed()
                        .thenComparing(f -> f.slug() == null ? "~" : f.slug()))
                .toList();
        long pieces = figures.stream().mapToLong(CategoryFigure::pieces).sum();
        BigDecimal value = figures.stream().map(CategoryFigure::value).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CatalogueStats(pieces, value, figures);
    }
}
