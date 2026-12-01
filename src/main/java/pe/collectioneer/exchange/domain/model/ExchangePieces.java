package pe.collectioneer.exchange.domain.model;

/** The two pieces of an exchange. They never change, so they can be read before locking anything. */
public record ExchangePieces(Long offeredCollectibleId, Long requestedCollectibleId) {
}
