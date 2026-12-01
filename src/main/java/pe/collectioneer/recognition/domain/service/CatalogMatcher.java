package pe.collectioneer.recognition.domain.service;

import pe.collectioneer.recognition.domain.model.CatalogCandidate;
import pe.collectioneer.recognition.domain.model.CatalogMatch;
import pe.collectioneer.recognition.domain.model.MatchSignals;
import pe.collectioneer.recognition.domain.model.MatchWeights;
import pe.collectioneer.recognition.domain.model.RecognitionThresholds;
import pe.collectioneer.recognition.domain.model.VisualIdentification;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Matcher between a photo and catalogue records. Deterministic and explainable on purpose: it only
 * ranks records, it never decides a sale.
 *
 * <p>Two signals since plan phase 4: what the vision model <em>read</em> (word overlap with the
 * record) and, when visual search ran, how close the photo is to the record's own photos
 * (embedding similarity). {@link MatchWeights} blends them with the category hit. Without visual
 * similarities the score is exactly the original text-only one, so the calibrated thresholds stay
 * valid whenever visual search is off or fails for a photo.
 */
public final class CatalogMatcher {

    public static final double MIN_SCORE = RecognitionThresholds.DEFAULTS.minMatchScore();
    private static final int MAX_RESULTS = 3;
    /** Share of the text score that comes from name coverage vs. coverage of what was read. */
    private static final double NAME = 0.6;
    private static final double QUERY = 0.3;
    /** Share of each name that the other side must back before a piece can be named. Not calibrated. */
    private static final double NAME_AGREEMENT = 0.7;
    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "of", "an", "in", "on", "edition", "version",
            "el", "la", "los", "las", "de", "del", "con", "en", "un", "una", "por", "para", "edicion");

    private final double minScore;
    private final MatchWeights weights;

    public CatalogMatcher() {
        this(MIN_SCORE);
    }

    public CatalogMatcher(double minScore) {
        this(minScore, MatchWeights.LEXICAL_ONLY);
    }

    /** {@code weights} applies when visual similarities are given; otherwise the text-only blend does. */
    public CatalogMatcher(double minScore, MatchWeights weights) {
        this.minScore = minScore;
        this.weights = weights;
    }

    public MatchWeights weights() {
        return weights;
    }

    /** The best (up to 3) records scoring at least the configured minimum. */
    public List<CatalogMatch> match(VisualIdentification identification, List<CatalogCandidate> catalogue) {
        return match(identification, catalogue, Map.of());
    }

    /**
     * Same, blending in {@code visualSimilarity}: collectible id → cosine similarity of its closest
     * photo. Records absent from the map count as visually unrelated (0). An empty map means visual
     * search did not run, and the text-only blend applies.
     */
    public List<CatalogMatch> match(VisualIdentification identification, List<CatalogCandidate> catalogue,
                                    Map<Long, Double> visualSimilarity) {
        return rank(identification, catalogue, visualSimilarity, MAX_RESULTS).stream()
                .filter(match -> match.score() >= minScore)
                .toList();
    }

    /**
     * Every record with a positive score, best first, ignoring the minimum: what threshold
     * calibration needs to see (admin diagnostics), never what users are shown.
     */
    public List<CatalogMatch> rank(VisualIdentification identification, List<CatalogCandidate> catalogue, int limit) {
        return rank(identification, catalogue, Map.of(), limit);
    }

    public List<CatalogMatch> rank(VisualIdentification identification, List<CatalogCandidate> catalogue,
                                   Map<Long, Double> visualSimilarity, int limit) {
        boolean visual = visualSimilarity != null && !visualSimilarity.isEmpty() && weights.usesVisual();
        Set<String> query = queryTokens(identification);
        if (query.isEmpty() && !visual) return List.of();
        Set<String> categoryQuery = tokens(firstNonBlank(identification.catalogCategory(), identification.category()));
        List<CatalogMatch> matches = new ArrayList<>();
        for (CatalogCandidate candidate : catalogue) {
            Parts parts = parts(query, categoryQuery, identification.catalogCategory(), candidate,
                    visual ? visualSimilarity.getOrDefault(candidate.collectibleId(), 0d) : null);
            double score = visual ? parts.hybrid(weights) : parts.textOnly();
            if (score > 0) matches.add(new CatalogMatch(candidate, round(score), parts.signals()));
        }
        matches.sort(Comparator.comparingDouble(CatalogMatch::score).reversed()
                .thenComparing(m -> m.candidate().collectibleId()));
        return matches.size() > limit ? List.copyOf(matches.subList(0, limit)) : List.copyOf(matches);
    }

    /** Text-only score (no visual signal), as before phase 4. */
    double score(Set<String> query, Set<String> categoryQuery, CatalogCandidate candidate) {
        return score(query, categoryQuery, null, candidate);
    }

    /** {@code categorySlug}: the taxonomy slug the model chose; equal slugs count as a category hit. */
    double score(Set<String> query, Set<String> categoryQuery, String categorySlug, CatalogCandidate candidate) {
        return parts(query, categoryQuery, categorySlug, candidate, null).textOnly();
    }

    /**
     * Raw parts of a score. {@code text} is name and query coverage weighted 0.6/0.3, in [0, 0.9];
     * the text-only score adds 0.1 for the category with the same arithmetic as before phase 4, so
     * calibrated thresholds see identical numbers.
     */
    private record Parts(double text, double category, Double visual) {
        double textOnly() {
            return Math.min(1, text + 0.1 * category);
        }

        double hybrid(MatchWeights weights) {
            double similarity = visual == null ? 0 : Math.max(0, visual);
            return Math.min(1, weights.visual() * similarity
                    + weights.lexical() * lexical()
                    + weights.category() * category);
        }

        double lexical() {
            return text / (NAME + QUERY);
        }

        MatchSignals signals() {
            return new MatchSignals(visual == null ? null : round(Math.max(0, visual)), round(lexical()), category);
        }
    }

    private static Parts parts(Set<String> query, Set<String> categoryQuery, String categorySlug,
                               CatalogCandidate candidate, Double visual) {
        Set<String> name = tokens(candidate.name());
        // A record without a usable name is never a text match (as before phase 4).
        if (name.isEmpty()) return new Parts(0, 0, visual);
        Set<String> category = tokens(candidate.category());
        double text = 0;
        if (!query.isEmpty()) {
            double nameCoverage = (double) intersection(query, name) / name.size();
            double queryCoverage = (double) intersection(query, document(candidate)) / query.size();
            text = NAME * nameCoverage + QUERY * queryCoverage;
        }
        boolean sameSlug = categorySlug != null && categorySlug.equals(candidate.categorySlug());
        double categoryHit = sameSlug || (!categoryQuery.isEmpty() && intersection(categoryQuery, category) > 0) ? 1 : 0;
        return new Parts(text, categoryHit, visual);
    }

    /**
     * Whether the scan and the record name the same thing, checked both ways. The score cannot tell:
     * two pieces of one franchise share most words, and the few that differ barely lower it.
     * <ul>
     * <li>The record (name, description, category) backs the product name the model gave. This fails
     * when the photo shows something the record never mentions, such as another edition.</li>
     * <li>What the model read, in any field, backs the record's name. This fails when the record is
     * more specific than the photo shows, such as a special edition of a plain controller.</li>
     * </ul>
     */
    public static boolean namesAgree(VisualIdentification identification, CatalogCandidate candidate) {
        return backed(tokens(identification.productName()), document(candidate))
                && backed(tokens(candidate.name()), queryTokens(identification));
    }

    private static boolean backed(Set<String> words, Set<String> evidence) {
        return !words.isEmpty() && (double) intersection(words, evidence) / words.size() >= NAME_AGREEMENT;
    }

    private static Set<String> document(CatalogCandidate candidate) {
        Set<String> document = new HashSet<>(tokens(candidate.name()));
        document.addAll(tokens(candidate.description()));
        document.addAll(tokens(candidate.category()));
        return document;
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
