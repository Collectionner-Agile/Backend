package pe.collectioneer.exchange.domain.repository;

import pe.collectioneer.exchange.domain.model.Exchange;
import pe.collectioneer.exchange.domain.model.ExchangePieces;
import pe.collectioneer.exchange.domain.model.PendingExchangeRef;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ExchangeRepositoryPort {
    Exchange save(Exchange exchange);

    Optional<Exchange> findById(Long id);

    /**
     * Like {@link #findById}, but locks the stored exchange until the transaction ends and so reads
     * what the previous holder committed. Lock the pieces first; must be the transaction's first read
     * of the exchange.
     */
    Optional<Exchange> findByIdForUpdate(Long id);

    /** The pieces of an exchange, without loading it. */
    Optional<ExchangePieces> findPieces(Long id);

    /** Exchanges the user proposed or received, newest first. */
    List<Exchange> findByParticipant(Long userId);

    /** Pending exchanges that offer or ask for any of these pieces. */
    List<PendingExchangeRef> findPendingWithAnyPiece(Collection<Long> collectibleIds);

    /** Pending exchanges that ask for this piece. */
    List<PendingExchangeRef> findPendingRequesting(Long collectibleId);

    /** Pending exchanges the user proposed or received. */
    List<PendingExchangeRef> findPendingByParticipant(Long userId);
}
