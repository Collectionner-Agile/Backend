package pe.collectioneer.exchange.domain.model;

/**
 * Points at an exchange that was pending when it was read. Nothing else of it is loaded: lock the
 * offered piece, then the exchange, and look again.
 */
public record PendingExchangeRef(Long exchangeId, Long offeredCollectibleId) {
}
