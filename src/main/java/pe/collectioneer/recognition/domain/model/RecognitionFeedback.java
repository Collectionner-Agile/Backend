package pe.collectioneer.recognition.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A user's answer about one analysis: the label that turns a scan into a training example. One per
 * analysis; a new answer replaces the previous one.
 */
public record RecognitionFeedback(
        UUID analysisId,
        FeedbackVerdict verdict,
        Long collectibleId,
        String correctedName,
        String correctedCategory,
        boolean implicit,
        Instant submittedAt,
        String correctedCategorySlug
) {
    public static final int MAX_NAME_LENGTH = 255;
    public static final int MAX_CATEGORY_LENGTH = 120;

    public RecognitionFeedback {
        Objects.requireNonNull(analysisId, "analysisId");
        Objects.requireNonNull(verdict, "verdict");
        Objects.requireNonNull(submittedAt, "submittedAt");
        correctedName = clean(correctedName, MAX_NAME_LENGTH, "corrected_name");
        correctedCategory = clean(correctedCategory, MAX_CATEGORY_LENGTH, "corrected_category");
        if (verdict == FeedbackVerdict.CHOSE_MATCH && collectibleId == null) {
            throw new BusinessRuleValidationException(
                    "Indica la pieza del catálogo elegida.", "FEEDBACK_COLLECTIBLE_REQUIRED");
        }
        if (correctedCategorySlug != null && correctedCategorySlug.isBlank()) correctedCategorySlug = null;
        if (verdict != FeedbackVerdict.INCORRECT && (correctedName != null || correctedCategory != null || correctedCategorySlug != null)) {
            throw new BusinessRuleValidationException(
                    "Solo una respuesta 'incorrect' puede llevar correcciones.", "FEEDBACK_CORRECTION_NOT_ALLOWED");
        }
    }

    public RecognitionFeedback(UUID analysisId, FeedbackVerdict verdict, Long collectibleId, String correctedName,
                               String correctedCategory, boolean implicit, Instant submittedAt) {
        this(analysisId, verdict, collectibleId, correctedName, correctedCategory, implicit, submittedAt, null);
    }

    private static String clean(String value, int maxLength, String field) {
        if (value == null || value.isBlank()) return null;
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new BusinessRuleValidationException(
                    field + " no puede superar " + maxLength + " caracteres.", "FEEDBACK_FIELD_TOO_LONG");
        }
        return trimmed;
    }
}
