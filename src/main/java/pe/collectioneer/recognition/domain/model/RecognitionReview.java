package pe.collectioneer.recognition.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A curator's verdict on one training photo. Only reviewed photos become training data by default,
 * so user feedback (noisy) is checked by a person before it teaches the model.
 */
public record RecognitionReview(
        UUID analysisId,
        ReviewDecision decision,
        String labelSlug,
        Long reviewerId,
        String note,
        Instant reviewedAt
) {
    public static final int MAX_NOTE_LENGTH = 255;

    public RecognitionReview {
        Objects.requireNonNull(analysisId, "analysisId");
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(reviewedAt, "reviewedAt");
        labelSlug = labelSlug == null || labelSlug.isBlank() ? null : labelSlug.trim();
        note = note == null || note.isBlank() ? null : note.trim();
        if (decision == ReviewDecision.DISCARDED && labelSlug != null) {
            throw new BusinessRuleValidationException("Una foto descartada no lleva etiqueta.", "REVIEW_LABEL_NOT_ALLOWED");
        }
        if (decision != ReviewDecision.DISCARDED && labelSlug == null) {
            throw new BusinessRuleValidationException("Indica la categoría de la foto.", "REVIEW_LABEL_REQUIRED");
        }
        if (note != null && note.length() > MAX_NOTE_LENGTH) {
            throw new BusinessRuleValidationException(
                    "La nota no puede superar " + MAX_NOTE_LENGTH + " caracteres.", "REVIEW_NOTE_TOO_LONG");
        }
    }
}
