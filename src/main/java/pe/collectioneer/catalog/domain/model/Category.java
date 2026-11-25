package pe.collectioneer.catalog.domain.model;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * One entry of the fixed taxonomy. The slug is permanent: it is what recognition predicts and
 * what training data is labelled with. Names and aliases can change.
 */
public record Category(
        Long id,
        String slug,
        String nameEs,
        String nameEn,
        String description,
        List<String> aliases,
        int position
) {
    public static final String SLUG_PATTERN = "[a-z0-9]+(-[a-z0-9]+)*";

    public Category {
        Objects.requireNonNull(slug, "slug");
        if (!slug.matches(SLUG_PATTERN)) throw new IllegalArgumentException("invalid category slug: " + slug);
        Objects.requireNonNull(nameEs, "nameEs");
        Objects.requireNonNull(nameEn, "nameEn");
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
    }

    /** Display name for the request's language; Spanish unless English is asked for. */
    public String name(Locale locale) {
        return locale != null && "en".equals(locale.getLanguage()) ? nameEn : nameEs;
    }
}
