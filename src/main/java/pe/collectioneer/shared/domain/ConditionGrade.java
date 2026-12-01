package pe.collectioneer.shared.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * The closed scale of the AI condition score (HU11): these five values and no other. It says how
 * well kept a piece looks in its photos; it does not authenticate or certify it. The reference
 * price that may come with it is a separate {@link PriceEstimate}.
 */
public enum ConditionGrade {
    EXCELLENT(10, "Excelente"),
    VERY_GOOD(8, "Muy bueno"),
    GOOD(6, "Bueno"),
    FAIR(4, "Regular"),
    POOR(2, "Deficiente");

    private final int score;
    private final String label;

    ConditionGrade(int score, String label) {
        this.score = score;
        this.label = label;
    }

    public int score() {
        return score;
    }

    public String label() {
        return label;
    }

    /** Only the exact text of one of the five scores; anything else is no grade, never rounded to one. */
    public static Optional<ConditionGrade> parse(String score) {
        return Arrays.stream(values()).filter(grade -> String.valueOf(grade.score).equals(score)).findFirst();
    }

    /** The grade of a stored score. */
    public static ConditionGrade of(int score) {
        return parse(String.valueOf(score))
                .orElseThrow(() -> new IllegalStateException("Not a condition score: " + score));
    }
}
