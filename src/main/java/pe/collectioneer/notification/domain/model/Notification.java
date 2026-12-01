package pe.collectioneer.notification.domain.model;

import java.time.Instant;

/**
 * Something that happened to the user, shown in the app's notification list.
 *
 * @param type       OUTBID, NEW_BID, WATCHED_BID, AUCTION_WON, AUCTION_LOST, AUCTION_SOLD,
 *                   AUCTION_UNSOLD, AUCTION_ENDED, SALE_PURCHASED, SALE_DELIVERED, SALE_RECEIVED,
 *                   SALE_COMPLETED, SALE_CANCELLED, EXCHANGE_PROPOSED, EXCHANGE_ACCEPTED,
 *                   EXCHANGE_REJECTED, EXCHANGE_CANCELLED or RATING_RECEIVED
 * @param targetType what it opens: "auction", "collectible", "sale", "exchange" or "profile" (a
 *                   user's, with the user id; null: nothing)
 */
public record Notification(
        Long id,
        Long userId,
        String type,
        String title,
        String body,
        String targetType,
        Long targetId,
        Instant createdAt,
        Instant readAt
) {
    public static Notification about(Long userId, String type, String title, String body, String targetType, Long targetId) {
        return new Notification(null, userId, type, cap(title, 200), cap(body, 1000), targetType, targetId, Instant.now(), null);
    }

    private static String cap(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }
}
