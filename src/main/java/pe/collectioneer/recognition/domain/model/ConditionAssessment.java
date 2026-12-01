package pe.collectioneer.recognition.domain.model;

import pe.collectioneer.shared.domain.ConditionGrade;
import pe.collectioneer.shared.domain.PriceEstimate;

import java.time.Instant;
import java.util.UUID;

/**
 * The server's own record of a condition assessment (HU11): the only place a published score comes
 * from. {@code usedAt} is set once, when a piece is published with it. The photos are not kept.
 */
public record ConditionAssessment(
        UUID id,
        Long userId,
        ConditionGrade grade,
        String observations,
        String modelVersion,
        Instant assessedAt,
        Instant usedAt,
        PriceEstimate price
) {
    /** Only its author can publish with it, and only once. */
    public boolean isUsableBy(Long userId) {
        return this.userId.equals(userId) && usedAt == null;
    }
}
