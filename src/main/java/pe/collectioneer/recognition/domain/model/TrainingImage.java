package pe.collectioneer.recognition.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * The photo of an analysis, kept only because the user consented to training use. The bytes live
 * either in the database row ({@code content}) or in object storage ({@code storageKey}), never both.
 */
public record TrainingImage(UUID analysisId, String mimeType, byte[] content, String storageKey) {
    public TrainingImage {
        Objects.requireNonNull(analysisId, "analysisId");
        Objects.requireNonNull(mimeType, "mimeType");
        if ((content == null) == (storageKey == null)) {
            throw new IllegalArgumentException("a training image has either inline content or a storage key");
        }
    }

    public TrainingImage(UUID analysisId, String mimeType, byte[] content) {
        this(analysisId, mimeType, content, null);
    }

    public static TrainingImage stored(UUID analysisId, String mimeType, String storageKey) {
        return new TrainingImage(analysisId, mimeType, null, storageKey);
    }

    public boolean inline() {
        return content != null;
    }
}
