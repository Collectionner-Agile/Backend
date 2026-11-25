package pe.collectioneer.recognition.domain.service;

import pe.collectioneer.recognition.domain.model.CatalogCandidate;
import pe.collectioneer.recognition.domain.model.CatalogMatch;
import pe.collectioneer.recognition.domain.model.RecognitionThresholds;
import pe.collectioneer.recognition.domain.model.VisualIdentification;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Lexical matcher between what a vision model read from a photo and catalogue records.
 * Deterministic and explainable on purpose: it only ranks records, it never decides a sale.
 */
public final class CatalogMatcher {

    public static final double MIN_SCORE = RecognitionThresholds.DEFAULTS.minMatchScore();
    private static final int MAX_RESULTS = 3;
    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "of", "an", "in", "on", "edition", "version",
            "el", "la", "los", "las", "de", "del", "con", "en", "un", "una", "por", "para", "edicion");

    private final double minScore;

    public CatalogMatcher() {
        this(MIN_SCORE);
    }

    public CatalogMatcher(double minScore) {
        this.minScore = minScore;
    }

    /** The best (up to 3) records scoring at least the configured minimum. */
    public List<CatalogMatch> match(VisualIdentification identification, List<CatalogCandidate> catalogue) {
        return rank(identification, catalogue, MAX_RESULTS).stream()
                .filter(match -> match.score() >= minScore)
                .toList();
    }

    /**
     * Every record with a positive score, best first, ignoring the minimum: what threshold
     * calibration needs to see (admin diagnostics), never what users are shown.
     */
    public List<CatalogMatch> rank(VisualIdentification identification, List<CatalogCandidate> catalogue, int limit) {
        Set<String> query = queryTokens(identification);
        if (query.isEmpty()) return List.of();
        Set<String> categoryQuery = tokens(firstNonBlank(identification.catalogCategory(), identification.category()));

        List<CatalogMatch> matches = new ArrayList<>();
        for (CatalogCandidate candidate : catalogue) {
            double score = score(query, categoryQuery, identification.catalogCategory(), candidate);
            if (score > 0) matches.add(new CatalogMatch(candidate, round(score)));
        }
        matches.sort(Comparator.comparingDouble(CatalogMatch::score).reversed()
                .thenComparing(m -> m.candidate().collectibleId()));
        return matches.size() > limit ? List.copyOf(matches.subList(0, limit)) : List.copyOf(matches);
    }

    double score(Set<String> query, Set<String> categoryQuery, CatalogCandidate candidate) {
        return score(query, categoryQuery, null, candidate);
    }

    /** {@code categorySlug}: the taxonomy slug the model chose; equal slugs count as a category hit. */
    double score(Set<String> query, Set<String> categoryQuery, String categorySlug, CatalogCandidate candidate) {
        Set<String> name = tokens(candidate.name());
        if (name.isEmpty()) return 0;
        Set<String> category = tokens(candidate.category());
        Set<String> document = new HashSet<>(name);
        document.addAll(tokens(candidate.description()));
        document.addAll(category);

        double nameCoverage = (double) intersection(query, name) / name.size();
        double queryCoverage = (double) intersection(query, document) / query.size();
        boolean sameSlug = categorySlug != null && categorySlug.equals(candidate.categorySlug());
        double categoryHit = sameSlug || (!categoryQuery.isEmpty() && intersection(categoryQuery, category) > 0) ? 1 : 0;
        return Math.min(1, 0.6 * nameCoverage + 0.3 * queryCoverage + 0.1 * categoryHit);
    }

    public static Set<String> queryTokens(VisualIdentification identification) {
        Set<String> query = new LinkedHashSet<>();
        query.addAll(tokens(identification.productName()));
        query.addAll(tokens(identification.brand()));
        query.addAll(tokens(identification.model()));
        identification.searchKeywords().forEach(keyword -> query.addAll(tokens(keyword)));
        identification.visibleText().forEach(text -> query.addAll(tokens(text)));
        return query;
    }

    static Set<String> tokens(String text) {
        if (text == null || text.isBlank()) return Set.of();
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        Set<String> result = new LinkedHashSet<>();
        for (String token : normalized.split("[^a-z0-9]+")) {
            if (token.length() >= 2 && !STOP_WORDS.contains(token)) result.add(token);
        }
        return result;
    }

    private static int intersection(Set<String> left, Set<String> right) {
        int count = 0;
        for (String token : left) if (right.contains(token)) count++;
        return count;
    }

    private static String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }

    private static double round(double value) {
        return Math.round(value * 1000d) / 1000d;
    }
}
