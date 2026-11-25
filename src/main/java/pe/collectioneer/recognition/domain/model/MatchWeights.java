package pe.collectioneer.recognition.domain.model;

/**
 * How the hybrid matcher (plan phase 4.4) blends its signals into one score:
 * {@code visual · similarity + lexical · text overlap + category · same category}.
 *
 * <p>The weights add up to 1 so scores stay in [0, 1] and the decision thresholds keep their
 * meaning. {@link #LEXICAL_ONLY} reproduces the original text-only matcher exactly; it is used
 * whenever visual search did not run for a photo.
 */
public record MatchWeights(double visual, double lexical, double category) {

    /** The text-only matcher of phases 1–3: 0.9 text overlap + 0.1 category. */
    public static final MatchWeights LEXICAL_ONLY = new MatchWeights(0, 0.9, 0.1);

    /** Starting point until ml/tune_hybrid.py measures better ones on the golden set. */
    public static final MatchWeights PROVISIONAL_HYBRID = new MatchWeights(0.5, 0.4, 0.1);

    public MatchWeights {
        if (visual < 0 || lexical < 0 || category < 0) {
            throw new IllegalArgumentException("match weights cannot be negative");
        }
        if (Math.abs(visual + lexical + category - 1) > 1e-6) {
            throw new IllegalArgumentException("match weights must add up to 1, got "
                    + (visual + lexical + category));
        }
    }

    public boolean usesVisual() {
        return visual > 0;
    }
}
