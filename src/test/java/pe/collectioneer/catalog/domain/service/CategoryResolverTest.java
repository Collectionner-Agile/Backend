package pe.collectioneer.catalog.domain.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.catalog.domain.model.Category;

import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CategoryResolverTest {

    private final CategoryResolver resolver = new CategoryResolver(List.of(
            new Category(1L, "reloj", "Relojes", "Watches", null, List.of("relojería vintage"), 1),
            new Category(2L, "lego-set", "LEGO y sets de construcción", "LEGO & building sets", null, List.of("Lego & Sets"), 0),
            new Category(3L, "carta-tcg", "Cartas coleccionables", "Trading cards", null, List.of("tcg & cartas"), 2)));

    @Test
    @DisplayName("Matches slug, names and aliases ignoring case, accents and punctuation")
    void resolvesExactKeys() {
        assertThat(resolver.resolve("Relojería Vintage")).map(Category::slug).contains("reloj");
        assertThat(resolver.resolve("RELOJES")).map(Category::slug).contains("reloj");
        assertThat(resolver.resolve("watches")).map(Category::slug).contains("reloj");
        assertThat(resolver.resolve("lego & sets")).map(Category::slug).contains("lego-set");
        assertThat(resolver.resolve("carta-tcg")).map(Category::slug).contains("carta-tcg");
        assertThat(resolver.resolve("TCG & Cartas")).map(Category::slug).contains("carta-tcg");
    }

    @Test
    @DisplayName("Never guesses: partial or unknown text stays unmapped")
    void doesNotGuess() {
        assertThat(resolver.resolve("reloj de bolsillo antiguo")).isEmpty();
        assertThat(resolver.resolve("Videojuegos")).isEmpty();
        assertThat(resolver.resolve(null)).isEmpty();
        assertThat(resolver.resolve("  ")).isEmpty();
    }

    @Test
    @DisplayName("Slugs come out in display order and names follow the language")
    void orderAndLocale() {
        assertThat(resolver.slugs()).containsExactly("lego-set", "reloj", "carta-tcg");
        assertThat(resolver.bySlug("reloj").orElseThrow().name(Locale.ENGLISH)).isEqualTo("Watches");
        assertThat(resolver.bySlug("reloj").orElseThrow().name(Locale.forLanguageTag("es-PE"))).isEqualTo("Relojes");
        assertThat(resolver.bySlug("Reloj")).isEmpty();
    }

    @Test
    @DisplayName("Slugs must be lower-case words joined by hyphens")
    void slugFormat() {
        assertThatThrownBy(() -> new Category(null, "Relojes Vintage", "a", "b", null, List.of(), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
