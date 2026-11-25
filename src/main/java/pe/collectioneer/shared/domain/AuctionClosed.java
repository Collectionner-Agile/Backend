package pe.collectioneer.shared.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

/**
 * Published after an auction is settled and committed. Listeners (notifications, e-mail) tell the
 * seller, the winner and the other bidders. {@code winnerId} and {@code winningBid} are null when
 * nobody bid.
 */
public record AuctionClosed(
        Long auctionId,
        Long collectibleId,
        Long auctioneerId,
        Long winnerId,
        BigDecimal winningBid,
        Set<Long> bidderIds,
        Instant closedAt
) {
    public boolean sold() {
        return winnerId != null;
    }
}
