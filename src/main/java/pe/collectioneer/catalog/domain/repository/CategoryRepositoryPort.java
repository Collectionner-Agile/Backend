package pe.collectioneer.catalog.domain.repository;

import pe.collectioneer.catalog.domain.model.Category;
import pe.collectioneer.catalog.domain.service.CategoryResolver;

import java.util.List;

public interface CategoryRepositoryPort {

    /** Every taxonomy entry, in display order. */
    List<Category> findAll();

    /** Inserts the entry or updates names, aliases and order of the one with the same slug. */
    Category upsert(Category category);

    default CategoryResolver resolver() {
        return new CategoryResolver(findAll());
    }
}
