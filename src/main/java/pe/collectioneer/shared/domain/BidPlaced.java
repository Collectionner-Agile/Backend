package pe.collectioneer.shared.domain;

import java.math.BigDecimal;

/**
 * A bid was accepted (published inside the bid's transaction; listeners act after commit).
 * {@code previousLeaderId} is who held the highest bid before, null on the first bid.
 */
public record BidPlaced(
        Long auctionId,
        Long collectibleId,
        Long auctioneerId,
        Long bidderId,
        BigDecimal amount,
        Long previousLeaderId
) {
}
