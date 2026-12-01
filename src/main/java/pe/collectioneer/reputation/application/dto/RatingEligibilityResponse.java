package pe.collectioneer.reputation.application.dto;

/**
 * Whether the current user may rate the operation now. {@code reason} is null or
 * RATING_NOT_ELIGIBLE or RATING_DUPLICATE; {@code rating} is the one already given, if any.
 */
public record RatingEligibilityResponse(
        boolean eligible,
        String reason,
        Long counterpartId,
        String counterpartName,
        RatingResponse rating
) {
}
