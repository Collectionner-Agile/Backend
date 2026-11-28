package pe.collectioneer.auction.domain.repository;

import pe.collectioneer.auction.domain.model.AuctionLiveEvent;

/**
 * Carries live auction events to every server instance, each of which pushes them to its own
 * connected clients. {@code local} (one instance) or {@code postgres} (LISTEN/NOTIFY, several).
 */
public interface AuctionEventBusPort {

    /** Best effort: a lost event only delays the update until the client's next refresh. */
    void publish(AuctionLiveEvent event);
}
