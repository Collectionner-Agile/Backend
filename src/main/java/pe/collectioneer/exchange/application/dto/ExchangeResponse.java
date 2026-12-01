package pe.collectioneer.exchange.application.dto;

/**
 * An exchange as its two participants see it. {@code status} is "pending", "accepted", "rejected"
 * or "cancelled"; the names of the people are their usernames. An image is null when the piece has
 * none or no longer exists.
 */
public record ExchangeResponse(
        Long id,
        String status,
        Long proposerId,
        String proposerName,
        Long recipientId,
        String recipientName,
        Long offeredCollectibleId,
        String offeredName,
        String offeredImageUrl,
        Long requestedCollectibleId,
        String requestedName,
        String requestedImageUrl,
        String message,
        String createdAt,
        String resolvedAt
) {
}
