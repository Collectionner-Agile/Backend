package pe.collectioneer.recognition.domain.model;

import java.util.Arrays;
import java.util.Optional;

/** What a user said about an analysis. The wire values are the mobile contract. */
public enum FeedbackVerdict {
    /** The identification (and its catalogue match, if any) is right. */
    CORRECT("correct"),
    /** The user picked one of the proposed catalogue matches. */
    CHOSE_MATCH("chose_match"),
    /** The identification is wrong; the correction fields may say what it really is. */
    INCORRECT("incorrect");

    private final String wire;

    FeedbackVerdict(String wire) {
        this.wire = wire;
    }

    public String wire() {
        return wire;
    }

    public static Optional<FeedbackVerdict> fromWire(String value) {
        return Arrays.stream(values()).filter(verdict -> verdict.wire.equals(value)).findFirst();
    }
}
