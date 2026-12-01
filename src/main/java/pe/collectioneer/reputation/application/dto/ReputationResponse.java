package pe.collectioneer.reputation.application.dto;

import java.util.List;

/** What anyone can read from a profile: {@code ratings} are the newest, at most 20. */
public record ReputationResponse(
        Long userId,
        Double average,
        long count,
        List<RatingResponse> ratings
) {
}
