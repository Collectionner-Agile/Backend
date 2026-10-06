package pe.collectioneer.auction.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.math.BigDecimal;
import java.time.Instant;

public class Bid {

    private Long id;
    private Long auctionId;
    private Long bidderId;
    private BigDecimal amount;
    private Instant createdAt;

    public Bid(Long id, Long auctionId, Long bidderId, BigDecimal amount, Instant createdAt) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleValidationException("El monto de la oferta debe ser estrictamente positivo.", "INVALID_BID_AMOUNT");
        }
        this.id = id;
        this.auctionId = auctionId;
        this.bidderId = bidderId;
        this.amount = amount;
        this.createdAt = createdAt != null ? createdAt : Instant.now();
    }

    public static Bid create(Long auctionId, Long bidderId, BigDecimal amount) {
        return new Bid(null, auctionId, bidderId, amount, Instant.now());
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getAuctionId() { return auctionId; }
    public Long getBidderId() { return bidderId; }
    public BigDecimal getAmount() { return amount; }
    public Instant getCreatedAt() { return createdAt; }
}
