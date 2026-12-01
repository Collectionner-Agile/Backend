package pe.collectioneer.shared.domain;

import java.util.Optional;

/**
 * The AI's rough price range for a piece, in whole soles (HU11). It comes from the model's own
 * general knowledge, with no market data: it is not an appraisal, and it never sets a piece's
 * declared value or a sale price.
 */
public record PriceEstimate(int min, int max) {

    public static final String CURRENCY = "PEN";
    private static final int HIGHEST = 1_000_000;
    /** A range wider than this says nothing about the price. */
    private static final int WIDEST_SPREAD = 10;

    /** A usable range, or nothing: a doubtful one is dropped, never repaired. */
    public static Optional<PriceEstimate> of(Long min, Long max) {
        if (min == null || max == null) return Optional.empty();
        if (min < 1 || max < min || max > HIGHEST || max > min * WIDEST_SPREAD) return Optional.empty();
        return Optional.of(new PriceEstimate(min.intValue(), max.intValue()));
    }

    /** The range of two stored columns, which are both set or both empty. */
    public static PriceEstimate stored(Integer min, Integer max) {
        return min == null || max == null ? null : new PriceEstimate(min, max);
    }
}
