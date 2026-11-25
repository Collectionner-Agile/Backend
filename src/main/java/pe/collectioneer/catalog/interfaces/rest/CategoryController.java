package pe.collectioneer.catalog.interfaces.rest;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.collectioneer.catalog.domain.model.Category;
import pe.collectioneer.catalog.domain.repository.CategoryRepositoryPort;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1/categories")
@Tag(name = "Categories", description = "Taxonomía fija de categorías del catálogo y del reconocimiento")
public class CategoryController {

    private final CategoryRepositoryPort categories;

    public CategoryController(CategoryRepositoryPort categories) {
        this.categories = categories;
    }

    public record CategoryResponse(
            String slug,
            String name,
            @JsonProperty("name_es") String nameEs,
            @JsonProperty("name_en") String nameEn,
            String description
    ) {
        static CategoryResponse from(Category category, Locale locale) {
            return new CategoryResponse(category.slug(), category.name(locale), category.nameEs(), category.nameEn(), category.description());
        }
    }

    @GetMapping
    @Operation(summary = "Listar la taxonomía de categorías (público)")
    public ResponseEntity<List<CategoryResponse>> list(Locale locale) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
                .body(categories.findAll().stream().map(category -> CategoryResponse.from(category, locale)).toList());
    }
}
