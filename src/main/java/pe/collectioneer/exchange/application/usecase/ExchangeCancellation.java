package pe.collectioneer.exchange.application.usecase;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.exchange.domain.model.Exchange;
import pe.collectioneer.exchange.domain.model.PendingExchangeRef;
import pe.collectioneer.exchange.domain.repository.ExchangeRepositoryPort;
import pe.collectioneer.shared.domain.ExchangeChanged;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.function.Function;

/** What every way of ending an exchange shares: free the offered piece and announce the outcome. */
@Component
class ExchangeCancellation {

    private final ExchangeRepositoryPort exchanges;
    private final CollectibleRepositoryPort collectibles;
    private final ApplicationEventPublisher events;

    ExchangeCancellation(ExchangeRepositoryPort exchanges, CollectibleRepositoryPort collectibles,
                         ApplicationEventPublisher events) {
        this.exchanges = exchanges;
        this.collectibles = collectibles;
        this.events = events;
    }

    /**
     * Cancels those that are still pending, in the transaction of whatever made them impossible,
     * and says why to the side that did not cause it.
     */
    public void cancelStillPending(Collection<PendingExchangeRef> refs, Function<Exchange, ExchangeChanged.Kind> reason) {
        refs.stream()
                .sorted(Comparator.comparing(PendingExchangeRef::offeredCollectibleId))
                .forEach(ref -> {
                    // The offered piece first, then the exchange: the same order as everywhere else.
                    var piece = collectibles.findByIdForUpdate(ref.offeredCollectibleId());
                    Exchange exchange = exchanges.findByIdForUpdate(ref.exchangeId()).orElse(null);
                    if (exchange == null || !exchange.isPending()) return;
                    exchange.forceCancel(Instant.now());
                    Exchange saved = exchanges.save(exchange);
                    piece.filter(offered -> saved.getId().equals(offered.getActiveExchangeId())).ifPresent(offered -> {
                        offered.unlinkFromExchange(saved.getId());
                        collectibles.save(offered);
                    });
                    publish(reason.apply(saved), saved);
                });
    }

    void publish(ExchangeChanged.Kind kind, Exchange exchange) {
        events.publishEvent(new ExchangeChanged(kind, exchange.getId(), exchange.getProposerId(),
                exchange.getRecipientId(), exchange.getOfferedName(), exchange.getRequestedName()));
    }
}
