package pe.collectioneer.shared.domain;

/** An auction without bids was withdrawn by its owner (published inside the deleting transaction). */
public record AuctionCancelled(Long auctionId) {
}
