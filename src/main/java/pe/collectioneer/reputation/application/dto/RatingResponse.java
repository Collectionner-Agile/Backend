package pe.collectioneer.reputation.application.dto;

/** {@code operationType} is "sale" or "exchange"; {@code raterName} is the author's username. */
public record RatingResponse(
        Long id,
        String operationType,
        Long operationId,
        int score,
        String comment,
        Long raterId,
        String raterName,
        Long ratedId,
        String createdAt,
        String updatedAt,
        String editableUntil
) {
}
