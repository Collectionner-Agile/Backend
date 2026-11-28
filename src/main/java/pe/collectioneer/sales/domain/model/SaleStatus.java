package pe.collectioneer.sales.domain.model;

/** Where a fixed-price sale stands. Only ACTIVE and RESERVED keep the piece blocked. */
public enum SaleStatus {
    /** Listed by the owner; anyone else can buy it. */
    ACTIVE,
    /** A buyer took it; waiting for the seller's delivery and the buyer's receipt. */
    RESERVED,
    /** Both sides confirmed; the piece belongs to the buyer. */
    COMPLETED,
    /** Withdrawn while active, or called off before any confirmation. */
    CANCELLED;

    public boolean isOpen() {
        return this == ACTIVE || this == RESERVED;
    }

    /** "active", "reserved"...: how clients see it, as with auctions' "open"/"closed". */
    public String apiName() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
