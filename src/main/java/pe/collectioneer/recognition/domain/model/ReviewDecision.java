package pe.collectioneer.recognition.domain.model;

import java.util.Arrays;
import java.util.Optional;

/** What a curator decided about a consented training photo. */
public enum ReviewDecision {
    /** The suggested label is right; the photo is training data under it. */
    ACCEPTED("accepted"),
    /** The photo is training data under a label the curator set. */
    CORRECTED("corrected"),
    /** Not usable for training (blurry, a person, a document, not a collectible...). */
    DISCARDED("discarded");

    private final String wire;

    ReviewDecision(String wire) {
        this.wire = wire;
    }

    public String wire() {
        return wire;
    }

    public static Optional<ReviewDecision> fromWire(String value) {
        return Arrays.stream(values()).filter(d -> d.wire.equals(value)).findFirst();
    }
}
