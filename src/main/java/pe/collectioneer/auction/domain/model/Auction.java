package pe.collectioneer.auction.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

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
    // Settlement: set once, when the auction closes after its deadline.
    private Instant closedAt;
    private Long winnerId;
    private BigDecimal winningBid;

    /** Rebuilds a stored auction, open or settled; only creation checks that the deadline is ahead. */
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
            Instant updatedAt,
            Instant closedAt,
            Long winnerId,
            BigDecimal winningBid) {
        this(id, collectibleId, communityId, auctioneerId, startingPrice, currentHighestBid, bidCount, deadline, isOpen,
                version, bids, createdAt, updatedAt);
        this.closedAt = closedAt;
        this.winnerId = winnerId;
        this.winningBid = winningBid;
    }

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
        if (deadline == null) {
            throw new BusinessRuleValidationException("La subasta necesita una fecha límite.", "INVALID_AUCTION_DEADLINE");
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
        if (deadline == null || deadline.isBefore(now)) {
            throw new BusinessRuleValidationException("La fecha límite de la subasta debe estar en el futuro.", "INVALID_AUCTION_DEADLINE");
        }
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

    /**
     * Closes an auction whose deadline has passed and fixes the result: the highest bid wins (the
     * earliest one if two were equal). Without bids the piece is unsold. Bidding stays allowed
     * up to the deadline itself, so settlement needs {@code now} strictly after it.
     */
    public AuctionOutcome settle(Instant now) {
        if (!isOpen || closedAt != null) {
            throw new BusinessRuleValidationException("La subasta ya está cerrada.", "AUCTION_ALREADY_CLOSED");
        }
        if (!now.isAfter(deadline)) {
            throw new BusinessRuleValidationException("La subasta todavía no vence.", "AUCTION_NOT_EXPIRED");
        }
        Optional<Bid> best = bids.stream()
                .max(Comparator.comparing(Bid::getAmount).thenComparing(Bid::getCreatedAt, Comparator.reverseOrder()));
        this.isOpen = false;
        this.closedAt = now;
        this.updatedAt = now;
        best.ifPresent(bid -> {
            this.winnerId = bid.getBidderId();
            this.winningBid = bid.getAmount();
        });
        return best.isPresent() ? AuctionOutcome.SOLD : AuctionOutcome.UNSOLD;
    }

    /** Open for bids at {@code now}: not closed and the deadline not passed. */
    public boolean acceptsBidsAt(Instant now) {
        return isOpen && !now.isAfter(deadline);
    }

    /** Everyone who bid, without repeats. */
    public java.util.Set<Long> bidderIds() {
        java.util.Set<Long> ids = new java.util.LinkedHashSet<>();
        bids.forEach(bid -> ids.add(bid.getBidderId()));
        return ids;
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
    public Instant getClosedAt() { return closedAt; }
    public Long getWinnerId() { return winnerId; }
    public BigDecimal getWinningBid() { return winningBid; }
}
