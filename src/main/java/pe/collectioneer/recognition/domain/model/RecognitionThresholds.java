package pe.collectioneer.recognition.domain.model;

/**
 * The four numbers that turn scores into a decision. The defaults were set by hand; they are
 * meant to be replaced by values calibrated on the golden set (ml/calibrate_thresholds.py) and
 * configured through recognition.thresholds.* without a code change.
 *
 * @param minConfidence below it the model is guessing: ask for another photo
 * @param strongMatch   best catalogue score needed to name a piece
 * @param minMargin     lead the best match needs over the second one
 * @param minMatchScore catalogue score below which a record is not even listed
 */
public record RecognitionThresholds(double minConfidence, double strongMatch, double minMargin, double minMatchScore) {

    public static final RecognitionThresholds DEFAULTS = new RecognitionThresholds(0.40, 0.60, 0.15, 0.30);

    public RecognitionThresholds {
        check("minConfidence", minConfidence);
        check("strongMatch", strongMatch);
        check("minMargin", minMargin);
        check("minMatchScore", minMatchScore);
        if (minMatchScore > strongMatch) {
            throw new IllegalArgumentException("minMatchScore cannot exceed strongMatch");
        }
    }

    private static void check(String name, double value) {
        if (Double.isNaN(value) || value < 0 || value > 1) {
            throw new IllegalArgumentException(name + " must be between 0 and 1");
        }
    }
}
