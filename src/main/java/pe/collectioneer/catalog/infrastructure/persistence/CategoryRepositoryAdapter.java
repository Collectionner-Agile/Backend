package pe.collectioneer.catalog.infrastructure.persistence;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.domain.model.Category;
import pe.collectioneer.catalog.domain.repository.CategoryRepositoryPort;

import java.util.Arrays;
import java.util.List;

@Component
public class CategoryRepositoryAdapter implements CategoryRepositoryPort {

    private static final String ALIAS_SEPARATOR = "|";

    private final SpringDataCategoryRepository categories;

    public CategoryRepositoryAdapter(SpringDataCategoryRepository categories) {
        this.categories = categories;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Category> findAll() {
        return categories.findAllByOrderByPositionAscSlugAsc().stream().map(CategoryRepositoryAdapter::toDomain).toList();
    }

    @Override
    @Transactional
    public Category upsert(Category category) {
        CategoryJpaEntity entity = categories.findBySlug(category.slug()).orElseGet(() -> new CategoryJpaEntity(category.slug()));
        entity.update(category.nameEs(), category.nameEn(), category.description(),
                String.join(ALIAS_SEPARATOR, category.aliases()), category.position());
        return toDomain(categories.save(entity));
    }

    static Category toDomain(CategoryJpaEntity e) {
        List<String> aliases = e.getAliases() == null || e.getAliases().isBlank()
                ? List.of()
                : Arrays.stream(e.getAliases().split("\\" + ALIAS_SEPARATOR)).map(String::trim).filter(a -> !a.isEmpty()).toList();
        return new Category(e.getId(), e.getSlug(), e.getNameEs(), e.getNameEn(), e.getDescription(), aliases, e.getPosition());
    }
}
