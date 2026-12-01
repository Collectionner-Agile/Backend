package pe.collectioneer.reputation.domain.model;

/**
 * A sale or an exchange as far as rating it goes. {@code secondUserId} is null while a sale has no
 * buyer; {@code completed} means the sale completed or the exchange was accepted.
 */
public record RatedOperation(
        RatedOperationType type,
        Long id,
        Long firstUserId,
        Long secondUserId,
        boolean completed
) {
    public boolean isParticipant(Long userId) {
        return userId != null && (userId.equals(firstUserId) || userId.equals(secondUserId));
    }

    /** The other participant; only meaningful for a participant. */
    public Long counterpartOf(Long userId) {
        return userId.equals(firstUserId) ? secondUserId : firstUserId;
    }
}
