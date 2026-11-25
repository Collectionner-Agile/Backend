package pe.collectioneer.recognition.domain.model;

public enum PurchaseStatus {
    /** A matching record is offered through an open auction; the final price is set by bidding. */
    AVAILABLE,
    /** A matching record exists but it is not currently offered. */
    UNAVAILABLE,
    /** No catalogue record resembles the photographed object. */
    NOT_IN_CATALOG,
    /** Evidence is insufficient or ambiguous; a person must confirm the match. */
    REQUIRES_VERIFICATION,
    /** The photograph does not show a collectible object the catalogue handles. */
    UNSUPPORTED_PRODUCT
}
