package pe.collectioneer.auction.infrastructure.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "auctions")
public class AuctionJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "collectible_id", nullable = false)
    private Long collectibleId;

    @Column(name = "community_id", nullable = false)
    private Long communityId;

    @Column(name = "auctioneer_id", nullable = false)
    private Long auctioneerId;

    @Column(name = "starting_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal startingPrice;

    @Column(name = "current_highest_bid", precision = 12, scale = 2)
    private BigDecimal currentHighestBid;

    @Column(name = "bid_count", nullable = false)
    private int bidCount;

    @Column(name = "deadline", nullable = false)
    private Instant deadline;

    @Column(name = "is_open", nullable = false)
    private boolean isOpen;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // V14: result of the auction, set once when it closes.
    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "winner_id")
    private Long winnerId;

    @Column(name = "winning_bid", precision = 12, scale = 2)
    private BigDecimal winningBid;

    public AuctionJpaEntity() {
    }

    public AuctionJpaEntity(
            Long id,
            Long collectibleId,
            Long communityId,
            Long auctioneerId,
            BigDecimal startingPrice,
            BigDecimal currentHighestBid,
            int bidCount,
            Instant deadline,
            boolean isOpen,
            Long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.collectibleId = collectibleId;
        this.communityId = communityId;
        this.auctioneerId = auctioneerId;
        this.startingPrice = startingPrice;
        this.currentHighestBid = currentHighestBid;
        this.bidCount = bidCount;
        this.deadline = deadline;
        this.isOpen = isOpen;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public void settlement(Instant closedAt, Long winnerId, BigDecimal winningBid) {
        this.closedAt = closedAt;
        this.winnerId = winnerId;
        this.winningBid = winningBid;
    }

    public Instant getClosedAt() { return closedAt; }
    public Long getWinnerId() { return winnerId; }
    public BigDecimal getWinningBid() { return winningBid; }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCollectibleId() { return collectibleId; }
    public void setCollectibleId(Long collectibleId) { this.collectibleId = collectibleId; }
    public Long getCommunityId() { return communityId; }
    public void setCommunityId(Long communityId) { this.communityId = communityId; }
    public Long getAuctioneerId() { return auctioneerId; }
    public void setAuctioneerId(Long auctioneerId) { this.auctioneerId = auctioneerId; }
    public BigDecimal getStartingPrice() { return startingPrice; }
    public void setStartingPrice(BigDecimal startingPrice) { this.startingPrice = startingPrice; }
    public BigDecimal getCurrentHighestBid() { return currentHighestBid; }
    public void setCurrentHighestBid(BigDecimal currentHighestBid) { this.currentHighestBid = currentHighestBid; }
    public int getBidCount() { return bidCount; }
    public void setBidCount(int bidCount) { this.bidCount = bidCount; }
    public Instant getDeadline() { return deadline; }
    public void setDeadline(Instant deadline) { this.deadline = deadline; }
    public boolean isOpen() { return isOpen; }
    public void setOpen(boolean open) { isOpen = open; }
    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
