package pe.collectioneer.shared.domain;

import java.math.BigDecimal;

/**
 * A fixed-price sale moved forward (published inside its transaction; listeners act after commit).
 * {@code actorId} is who did it; {@code buyerId} is null while the sale is only listed.
 */
public record SaleChanged(
        Kind kind,
        Long saleId,
        Long collectibleId,
        Long sellerId,
        Long buyerId,
        BigDecimal price,
        Long actorId
) {
    public enum Kind {
        /** A buyer reserved the piece. */
        PURCHASED,
        /** The seller confirmed the delivery; the buyer still has to confirm receipt. */
        DELIVERY_CONFIRMED,
        /** The buyer confirmed the receipt; the seller still has to confirm delivery. */
        RECEIPT_CONFIRMED,
        /** Both confirmed; the piece changed hands. */
        COMPLETED,
        /** A reservation was called off (an active listing withdrawn tells nobody). */
        CANCELLED,
        /** A reservation was called off because {@code actorId} deleted their account. */
        ACCOUNT_CLOSED
    }
}
