package pe.collectioneer.sales.infrastructure.persistence;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "sales")
public class SaleJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "collectible_id", nullable = false)
    private Long collectibleId;

    @Column(name = "seller_id")
    private Long sellerId;

    @Column(name = "buyer_id")
    private Long buyerId;

    @Column(name = "price", nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "reserved_at")
    private Instant reservedAt;

    @Column(name = "seller_confirmed_at")
    private Instant sellerConfirmedAt;

    @Column(name = "buyer_confirmed_at")
    private Instant buyerConfirmedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private Long cancelledBy;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected SaleJpaEntity() {
    }

    public SaleJpaEntity(Long id, Long collectibleId, Long sellerId, Long buyerId, BigDecimal price, String status,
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

    public Long getId() { return id; }
    public Long getCollectibleId() { return collectibleId; }
    public Long getSellerId() { return sellerId; }
    public Long getBuyerId() { return buyerId; }
    public BigDecimal getPrice() { return price; }
    public String getStatus() { return status; }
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
