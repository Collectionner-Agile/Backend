package pe.collectioneer.catalog.domain.service;

import pe.collectioneer.catalog.domain.model.Category;
import pe.collectioneer.catalog.domain.model.SearchText;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Maps free text ("Relojería Vintage", "relojes", "reloj", "Watches") to a taxonomy entry by
 * exact match on its slug, names or aliases, ignoring case, accents and punctuation. It never
 * guesses: text that matches nothing stays unmapped and is left for a person to classify.
 */
public final class CategoryResolver {

    private final Map<String, Category> byKey = new HashMap<>();
    private final Map<String, Category> bySlug = new HashMap<>();

    public CategoryResolver(List<Category> categories) {
        for (Category category : categories) {
            bySlug.put(category.slug(), category);
            register(category.slug(), category);
            register(category.nameEs(), category);
            register(category.nameEn(), category);
            category.aliases().forEach(alias -> register(alias, category));
        }
    }

    private void register(String text, Category category) {
        String key = key(text);
        if (!key.isEmpty()) byKey.putIfAbsent(key, category);
    }

    public Optional<Category> resolve(String text) {
        if (text == null) return Optional.empty();
        return Optional.ofNullable(byKey.get(key(text)));
    }

    public Optional<Category> bySlug(String slug) {
        return slug == null ? Optional.empty() : Optional.ofNullable(bySlug.get(slug));
    }

    public List<String> slugs() {
        return bySlug.values().stream()
                .sorted((a, b) -> a.position() != b.position() ? Integer.compare(a.position(), b.position()) : a.slug().compareTo(b.slug()))
                .map(Category::slug)
                .toList();
    }

    /** "Lego & Sets" -> "lego sets", "carta-tcg" -> "carta tcg". */
    static String key(String text) {
        return SearchText.normalize(text).replaceAll("[^a-z0-9]+", " ").trim();
    }
}
