package pe.collectioneer.auction.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Auction {

    private Long id;
    private Long collectibleId;
    private Long communityId;
    private Long auctioneerId;
    private BigDecimal startingPrice;
    private BigDecimal currentHighestBid;
    private int bidCount;
    private Instant deadline;
    private boolean isOpen;
    private Long version;
    private List<Bid> bids;
    private Instant createdAt;
    private Instant updatedAt;

    public Auction(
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
            List<Bid> bids,
            Instant createdAt,
            Instant updatedAt) {

        if (startingPrice == null || startingPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleValidationException("El precio de inicio de la subasta debe ser mayor a cero.", "INVALID_STARTING_PRICE");
        }
        if (deadline == null || deadline.isBefore(Instant.now())) {
            throw new BusinessRuleValidationException("La fecha límite de la subasta debe estar en el futuro.", "INVALID_AUCTION_DEADLINE");
        }

        this.id = id;
        this.collectibleId = collectibleId;
        this.communityId = communityId;
        this.auctioneerId = auctioneerId;
        this.startingPrice = startingPrice;
        this.currentHighestBid = currentHighestBid != null ? currentHighestBid : startingPrice;
        this.bidCount = bidCount;
        this.deadline = deadline;
        this.isOpen = isOpen;
        this.version = version != null ? version : 0L;
        this.bids = bids != null ? new ArrayList<>(bids) : new ArrayList<>();
        this.createdAt = createdAt != null ? createdAt : Instant.now();
        this.updatedAt = updatedAt != null ? updatedAt : Instant.now();
    }

    public static Auction createNew(
            Long collectibleId,
            Long communityId,
            Long auctioneerId,
            BigDecimal startingPrice,
            Instant deadline) {

        Instant now = Instant.now();
        return new Auction(
                null,
                collectibleId,
                communityId,
                auctioneerId,
                startingPrice,
                startingPrice,
                0,
                deadline,
                true,
                0L,
                new ArrayList<>(),
                now,
                now
        );
    }

    public Bid placeBid(Long bidderId, BigDecimal amount, Instant now) {
        // Invariant 1: Auction must be open and not expired
        if (!this.isOpen || now.isAfter(this.deadline)) {
            this.isOpen = false;
            throw new BusinessRuleValidationException("La subasta se encuentra cerrada o ha alcanzado su fecha límite.", "AUCTION_CLOSED");
        }

        // Invariant 2: Auctioneer cannot place a bid on their own auction
        if (this.auctioneerId.equals(bidderId)) {
            throw new BusinessRuleValidationException("El custodio o subastador no puede realizar pujas en su propia subasta.", "SELF_BIDDING_FORBIDDEN");
        }

        // Invariant 3: Amount must exceed current highest bid (or >= startingPrice if first bid)
        if (this.bidCount > 0 && amount.compareTo(this.currentHighestBid) <= 0) {
            throw new BusinessRuleValidationException(
                    "La oferta debe ser estrictamente mayor a la puja actual de S/ " + this.currentHighestBid,
                    "BID_AMOUNT_TOO_LOW"
            );
        } else if (this.bidCount == 0 && amount.compareTo(this.startingPrice) < 0) {
            throw new BusinessRuleValidationException(
                    "La primera oferta debe ser al menos igual al precio inicial de S/ " + this.startingPrice,
                    "BID_AMOUNT_TOO_LOW"
            );
        }

        Bid newBid = Bid.create(this.id, bidderId, amount);
        this.bids.add(0, newBid); // Insert at beginning (newest first)
        this.currentHighestBid = amount;
        this.bidCount++;
        this.updatedAt = now;

        return newBid;
    }

    public void closeAuction() {
        this.isOpen = false;
        this.updatedAt = Instant.now();
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCollectibleId() { return collectibleId; }
    public Long getCommunityId() { return communityId; }
    public Long getAuctioneerId() { return auctioneerId; }
    public BigDecimal getStartingPrice() { return startingPrice; }
    public BigDecimal getCurrentHighestBid() { return currentHighestBid; }
    public int getBidCount() { return bidCount; }
    public Instant getDeadline() { return deadline; }
    public boolean isOpen() { return isOpen; }
    public Long getVersion() { return version; }
    public List<Bid> getBids() { return Collections.unmodifiableList(bids); }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
