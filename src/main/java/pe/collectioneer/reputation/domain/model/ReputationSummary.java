package pe.collectioneer.reputation.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** How many ratings someone has and their average, with one decimal (null without ratings). */
public record ReputationSummary(long count, Double average) {

    public static ReputationSummary of(long count, Double exactAverage) {
        return new ReputationSummary(count, count == 0 || exactAverage == null ? null
                : BigDecimal.valueOf(exactAverage).setScale(1, RoundingMode.HALF_UP).doubleValue());
    }
}
