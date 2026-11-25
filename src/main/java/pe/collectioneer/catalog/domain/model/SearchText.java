package pe.collectioneer.catalog.domain.model;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Accent-free, lower-case text of a collectible, stored next to it so that a plain
 * {@code LIKE '%token%'} finds "pokemon" in "Pokémon" on any database. Same normalisation as the
 * recognition matcher's tokens.
 */
public final class SearchText {

    private SearchText() {
    }

    public static String of(String... parts) {
        String joined = Stream.of(parts).filter(Objects::nonNull).collect(Collectors.joining(" "));
        return normalize(joined);
    }

    public static String normalize(String text) {
        if (text == null) return "";
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .trim();
    }
}
