package pe.collectioneer.shared.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A bid was accepted (published inside the bid's transaction; listeners act after commit).
 * {@code previousLeaderId} is who held the highest bid before, null on the first bid;
 * {@code bidCount} counts this bid.
 */
public record BidPlaced(
        Long auctionId,
        Long collectibleId,
        Long auctioneerId,
        Long bidderId,
        BigDecimal amount,
        Long previousLeaderId,
        int bidCount,
        String bidderName,
        Instant placedAt,
        Instant deadline
) {
}
