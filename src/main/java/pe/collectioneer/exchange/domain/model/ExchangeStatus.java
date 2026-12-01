package pe.collectioneer.exchange.domain.model;

/** Where an exchange stands. Only PENDING keeps the offered piece committed. */
public enum ExchangeStatus {
    PENDING,
    ACCEPTED,
    REJECTED,
    CANCELLED;

    /** "pending", "accepted"...: how clients see it, as with sales. */
    public String apiName() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }
}
