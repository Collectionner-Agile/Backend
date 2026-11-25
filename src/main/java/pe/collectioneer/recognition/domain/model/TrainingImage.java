package pe.collectioneer.recognition.domain.model;

import java.util.Objects;
import java.util.UUID;

/** The photo of an analysis, kept only because the user consented to training use. */
public record TrainingImage(UUID analysisId, String mimeType, byte[] content) {
    public TrainingImage {
        Objects.requireNonNull(analysisId, "analysisId");
        Objects.requireNonNull(mimeType, "mimeType");
        Objects.requireNonNull(content, "content");
    }
}
