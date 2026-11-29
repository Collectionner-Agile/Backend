package pe.collectioneer.sales.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.ResourceConflictException;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A piece offered at a fixed price (HU05). There is no payment gateway: the platform records who
 * bought it and both confirmations; money and delivery are arranged between the two collectors.
 *
 * <pre>
 * ACTIVE --purchase--> RESERVED --seller delivers + buyer receives--> COMPLETED
 *   |                     |
 *   +--cancel (seller)    +--cancel (either side, before any confirmation)--> CANCELLED
 * </pre>
 *
 * Every rule lives here, not in the clients. Concurrent purchases are settled by the version: the
 * first one to commit wins and the other gets a conflict.
 */
public class Sale {

    private Long id;
    private final Long collectibleId;
    private final Long sellerId;
    private Long buyerId;
    private final BigDecimal price;
    private SaleStatus status;
    private final Instant createdAt;
    private Instant updatedAt;
    private Instant reservedAt;
    private Instant sellerConfirmedAt;
    private Instant buyerConfirmedAt;
    private Instant completedAt;
    private Instant cancelledAt;
    private Long cancelledBy;
    private final Long version;

    /** Rebuilds a stored sale. */
    public Sale(Long id, Long collectibleId, Long sellerId, Long buyerId, BigDecimal price, SaleStatus status,
                Instant createdAt, Instant updatedAt, Instant reservedAt, Instant sellerConfirmedAt,
                Instant buyerConfirmedAt, Instant completedAt, Instant cancelledAt, Long cancelledBy, Long version) {
        this.id = id;
        this.collectibleId = collectibleId;
        this.sellerId = sellerId;
        this.buyerId = buyerId;
        this.price = price;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.reservedAt = reservedAt;
        this.sellerConfirmedAt = sellerConfirmedAt;
        this.buyerConfirmedAt = buyerConfirmedAt;
        this.completedAt = completedAt;
        this.cancelledAt = cancelledAt;
        this.cancelledBy = cancelledBy;
        this.version = version;
    }

    /** The owner lists a piece; the caller has already checked ownership and that the piece is free. */
    public static Sale list(Long collectibleId, Long sellerId, BigDecimal price, Instant now) {
        if (collectibleId == null) {
            throw new BusinessRuleValidationException("Indica la pieza que quieres vender.", "INVALID_SALE");
        }
        if (price == null || price.signum() <= 0) {
            throw new BusinessRuleValidationException("El precio de venta debe ser mayor a cero.", "INVALID_SALE_PRICE");
        }
        if (price.scale() > 2 || price.precision() - price.scale() > 10) {
            throw new BusinessRuleValidationException("El precio admite hasta 10 cifras enteras y 2 decimales.", "INVALID_SALE_PRICE");
        }
        return new Sale(null, collectibleId, sellerId, null, price, SaleStatus.ACTIVE, now, now,
                null, null, null, null, null, null, null);
    }

    /** The sale a won auction turns into: already reserved for the winner, at the winning bid. */
    public static Sale reservedForAuctionWinner(Long collectibleId, Long sellerId, Long winnerId, BigDecimal winningBid,
                                                Instant now) {
        Sale sale = list(collectibleId, sellerId, winningBid, now);
        sale.purchase(winnerId, now);
        return sale;
    }

    /** HU05 scenarios 1–3: buy an active sale, never one that is taken or your own. */
    public void purchase(Long buyerId, Instant now) {
        if (status != SaleStatus.ACTIVE) {
            throw new ResourceConflictException("Esta pieza ya no está disponible para la compra.", "SALE_NOT_AVAILABLE");
        }
        if (sellerId.equals(buyerId)) {
            throw new BusinessRuleValidationException("No puedes comprar una pieza que publicaste tú.", "SELF_PURCHASE_FORBIDDEN");
        }
        this.buyerId = buyerId;
        this.status = SaleStatus.RESERVED;
        this.reservedAt = now;
        this.updatedAt = now;
    }

    /**
     * The seller says the piece was handed over. Repeating it changes nothing.
     *
     * @return true when this confirmation completed the sale
     */
    public boolean confirmDelivery(Long userId, Instant now) {
        requireReserved();
        if (!sellerId.equals(userId)) {
            throw new UnauthorizedOperationException("Solo quien vende puede confirmar la entrega.");
        }
        if (sellerConfirmedAt == null) {
            sellerConfirmedAt = now;
            updatedAt = now;
        }
        return completeIfBothConfirmed(now);
    }

    /**
     * The buyer says the piece arrived. Repeating it changes nothing.
     *
     * @return true when this confirmation completed the sale
     */
    public boolean confirmReceipt(Long userId, Instant now) {
        requireReserved();
        if (!userId.equals(buyerId)) {
            throw new UnauthorizedOperationException("Solo quien compra puede confirmar la recepción.");
        }
        if (buyerConfirmedAt == null) {
            buyerConfirmedAt = now;
            updatedAt = now;
        }
        return completeIfBothConfirmed(now);
    }

    /**
     * The seller withdraws an active sale; either side calls off a reservation as long as nobody
     * has confirmed yet (after that, the exchange is under way and must be finished).
     */
    public void cancel(Long userId, Instant now) {
        if (!status.isOpen()) {
            throw new BusinessRuleValidationException("Esta venta ya terminó.", "SALE_NOT_CANCELLABLE");
        }
        boolean seller = sellerId.equals(userId);
        boolean buyer = userId.equals(buyerId);
        if (status == SaleStatus.ACTIVE && !seller) {
            throw new UnauthorizedOperationException("Solo quien publicó la venta puede retirarla.");
        }
        if (status == SaleStatus.RESERVED) {
            if (!seller && !buyer) {
                throw new UnauthorizedOperationException("Solo quien vende o quien compra puede anular la operación.");
            }
            if (sellerConfirmedAt != null || buyerConfirmedAt != null) {
                throw new BusinessRuleValidationException(
                        "La entrega ya se confirmó en parte: termina la operación en lugar de anularla.", "SALE_CONFIRMATION_STARTED");
            }
        }
        forceCancel(userId, now);
    }

    /** Ends an open sale without the usual checks; used when one of the accounts is deleted. */
    public void forceCancel(Long byUserId, Instant now) {
        if (!status.isOpen()) return;
        status = SaleStatus.CANCELLED;
        cancelledAt = now;
        cancelledBy = byUserId;
        updatedAt = now;
    }

    public boolean involves(Long userId) {
        return userId != null && (userId.equals(sellerId) || userId.equals(buyerId));
    }

    private void requireReserved() {
        if (status != SaleStatus.RESERVED) {
            throw new BusinessRuleValidationException("La operación no está pendiente de confirmación.", "SALE_NOT_RESERVED");
        }
    }

    private boolean completeIfBothConfirmed(Instant now) {
        if (status == SaleStatus.RESERVED && sellerConfirmedAt != null && buyerConfirmedAt != null) {
            status = SaleStatus.COMPLETED;
            completedAt = now;
            updatedAt = now;
            return true;
        }
        return false;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCollectibleId() { return collectibleId; }
    public Long getSellerId() { return sellerId; }
    public Long getBuyerId() { return buyerId; }
    public BigDecimal getPrice() { return price; }
    public SaleStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getReservedAt() { return reservedAt; }
    public Instant getSellerConfirmedAt() { return sellerConfirmedAt; }
    public Instant getBuyerConfirmedAt() { return buyerConfirmedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public Long getCancelledBy() { return cancelledBy; }
    public Long getVersion() { return version; }
}
