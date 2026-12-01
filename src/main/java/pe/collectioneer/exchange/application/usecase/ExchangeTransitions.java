package pe.collectioneer.exchange.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.exchange.application.dto.ExchangeResponse;
import pe.collectioneer.exchange.domain.model.Exchange;
import pe.collectioneer.exchange.domain.model.ExchangePieces;
import pe.collectioneer.exchange.domain.model.PendingExchangeRef;
import pe.collectioneer.exchange.domain.repository.ExchangeRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.ExchangeChanged;
import pe.collectioneer.shared.domain.ResourceConflictException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The answers to a pending exchange. Each runs in one transaction with its pieces, so the exchange
 * and the pieces never disagree; who may do what is in {@link Exchange}. Locks are always taken in
 * the same order: the pieces by id, then the exchanges.
 */
@Service
public class ExchangeTransitions {

    private final ExchangeRepositoryPort exchanges;
    private final CollectibleRepositoryPort collectibles;
    private final ExchangeResponses responses;
    private final ExchangeCancellation cancellation;

    ExchangeTransitions(ExchangeRepositoryPort exchanges, CollectibleRepositoryPort collectibles,
                        ExchangeResponses responses, ExchangeCancellation cancellation) {
        this.exchanges = exchanges;
        this.collectibles = collectibles;
        this.responses = responses;
        this.cancellation = cancellation;
    }

    /**
     * HU07 scenario 1: the two pieces swap owners and both are free again; every other pending
     * exchange with either piece is cancelled.
     */
    @Transactional
    public ExchangeResponse accept(Long exchangeId) {
        Long userId = SecurityUtils.getRequiredCurrentUserId();
        ExchangePieces ids = pieces(exchangeId);
        List<Long> both = List.of(ids.offeredCollectibleId(), ids.requestedCollectibleId());

        // The other proposals' offered pieces are locked with these two, all in one ordered pass.
        List<Long> toLock = new ArrayList<>(both);
        exchanges.findPendingWithAnyPiece(both).forEach(ref -> toLock.add(ref.offeredCollectibleId()));
        Map<Long, CollectibleItem> locked = PieceLocks.lock(collectibles, toLock);

        Exchange exchange = load(exchangeId);
        exchange.accept(userId, Instant.now());
        CollectibleItem offered = locked.get(ids.offeredCollectibleId());
        CollectibleItem requested = locked.get(ids.requestedCollectibleId());
        requireStillTradable(exchange, offered, requested);

        offered.unlinkFromExchange(exchange.getId());
        offered.transferTo(exchange.getRecipientId());
        requested.transferTo(exchange.getProposerId());
        collectibles.save(offered);
        collectibles.save(requested);
        Exchange saved = exchanges.save(exchange);

        // With both pieces locked no new proposal can name them; one that got in just before the
        // locks has an offered piece we do not hold, and the safe answer is to start again.
        List<PendingExchangeRef> others = exchanges.findPendingWithAnyPiece(both);
        if (others.stream().anyMatch(ref -> !locked.containsKey(ref.offeredCollectibleId()))) {
            throw new ResourceConflictException(
                    "El intercambio cambió mientras se procesaba. Inténtalo nuevamente.", "CONCURRENT_MODIFICATION");
        }
        cancellation.cancelStillPending(others, cancelled -> ExchangeChanged.Kind.PIECE_UNAVAILABLE);
        cancellation.publish(ExchangeChanged.Kind.ACCEPTED, saved);
        return responses.of(saved);
    }

    /** HU07 scenario 2. */
    @Transactional
    public ExchangeResponse reject(Long exchangeId) {
        return release(exchangeId, (exchange, userId) -> exchange.reject(userId, Instant.now()),
                ExchangeChanged.Kind.REJECTED);
    }

    @Transactional
    public ExchangeResponse cancel(Long exchangeId) {
        return release(exchangeId, (exchange, userId) -> exchange.cancel(userId, Instant.now()),
                ExchangeChanged.Kind.WITHDRAWN);
    }

    /** Ends an exchange without a swap: only the offered piece has anything to give back. */
    private ExchangeResponse release(Long exchangeId, BiConsumer<Exchange, Long> end, ExchangeChanged.Kind kind) {
        Long userId = SecurityUtils.getRequiredCurrentUserId();
        ExchangePieces ids = pieces(exchangeId);
        var offered = collectibles.findByIdForUpdate(ids.offeredCollectibleId());
        Exchange exchange = load(exchangeId);
        end.accept(exchange, userId);
        Exchange saved = exchanges.save(exchange);
        offered.filter(piece -> saved.getId().equals(piece.getActiveExchangeId())).ifPresent(piece -> {
            piece.unlinkFromExchange(saved.getId());
            collectibles.save(piece);
        });
        cancellation.publish(kind, saved);
        return responses.of(saved);
    }

    /**
     * The offered piece must still be committed here; the requested one must still be the
     * recipient's and free. Otherwise nothing changes and the exchange stays pending.
     */
    private static void requireStillTradable(Exchange exchange, CollectibleItem offered, CollectibleItem requested) {
        if (offered == null || !exchange.getId().equals(offered.getActiveExchangeId())
                || !offered.getOwnerId().equals(exchange.getProposerId())) {
            throw new ResourceConflictException(
                    "La pieza ofrecida ya no está disponible para este intercambio.", "EXCHANGE_PIECE_COMMITTED");
        }
        if (requested == null || requested.isLinkedToProcess()
                || !requested.getOwnerId().equals(exchange.getRecipientId())) {
            throw new ResourceConflictException(
                    "La pieza que te piden está comprometida en una venta, subasta u otro intercambio.",
                    "EXCHANGE_PIECE_COMMITTED");
        }
    }

    private ExchangePieces pieces(Long exchangeId) {
        return exchanges.findPieces(exchangeId).orElseThrow(() -> new EntityNotFoundException("Intercambio", exchangeId));
    }

    private Exchange load(Long exchangeId) {
        return exchanges.findByIdForUpdate(exchangeId)
                .orElseThrow(() -> new EntityNotFoundException("Intercambio", exchangeId));
    }
}
