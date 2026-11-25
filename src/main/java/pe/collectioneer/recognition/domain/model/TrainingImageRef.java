package pe.collectioneer.recognition.domain.model;

import java.util.UUID;

/** A stored photo without its bytes; {@code storageKey} is null when the bytes are in the row. */
public record TrainingImageRef(UUID analysisId, String storageKey) {
}
