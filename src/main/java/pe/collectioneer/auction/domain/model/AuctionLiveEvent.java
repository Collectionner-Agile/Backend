package pe.collectioneer.auction.domain.model;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * What clients watching an auction are told the moment it happens. Fields not relevant to the
 * {@code type} are null.
 *
 * <ul>
 *   <li>{@code bid}: a bid was accepted: amount (the new highest), bidCount, bidderName, at,
 *       deadline;</li>
 *   <li>{@code closed}: the auction was settled: sold, winnerName, winningBid, closedAt;</li>
 *   <li>{@code cancelled}: the owner withdrew it (it had no bids).</li>
 * </ul>
 */
public record AuctionLiveEvent(
        String type,
        Long auctionId,
        BigDecimal amount,
        Integer bidCount,
        String bidderName,
        Instant at,
        Instant deadline,
        Boolean sold,
        String winnerName,
        BigDecimal winningBid,
        Instant closedAt
) {
    public static final String BID = "bid";
    public static final String CLOSED = "closed";
    public static final String CANCELLED = "cancelled";

    public static AuctionLiveEvent bid(Long auctionId, BigDecimal amount, int bidCount, String bidderName, Instant at,
                                       Instant deadline) {
        return new AuctionLiveEvent(BID, auctionId, amount, bidCount, bidderName, at, deadline, null, null, null, null);
    }

    public static AuctionLiveEvent closed(Long auctionId, boolean sold, String winnerName, BigDecimal winningBid,
                                          Instant closedAt) {
        return new AuctionLiveEvent(CLOSED, auctionId, null, null, null, null, null, sold, winnerName, winningBid, closedAt);
    }

    public static AuctionLiveEvent cancelled(Long auctionId) {
        return new AuctionLiveEvent(CANCELLED, auctionId, null, null, null, null, null, null, null, null, null);
    }
}
