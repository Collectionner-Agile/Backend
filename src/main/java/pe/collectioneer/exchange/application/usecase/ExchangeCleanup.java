package pe.collectioneer.exchange.application.usecase;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pe.collectioneer.exchange.domain.repository.ExchangeRepositoryPort;
import pe.collectioneer.shared.domain.CollectibleDeletionRequested;
import pe.collectioneer.shared.domain.ExchangeChanged;
import pe.collectioneer.shared.domain.SaleChanged;
import pe.collectioneer.shared.domain.UserAccountDeletionRequested;

/**
 * Cancels the pending exchanges that something else made impossible, releasing their offered
 * pieces. Runs inside the transaction of what caused it: if that fails, nothing here happens.
 */
@Component
class ExchangeCleanup {

    private final ExchangeRepositoryPort exchanges;
    private final ExchangeCancellation cancellation;

    ExchangeCleanup(ExchangeRepositoryPort exchanges, ExchangeCancellation cancellation) {
        this.exchanges = exchanges;
        this.cancellation = cancellation;
    }

    /** Neither the proposals the account made nor those waiting for its answer can go on. */
    @EventListener
    void on(UserAccountDeletionRequested event) {
        cancellation.cancelStillPending(exchanges.findPendingByParticipant(event.userId()),
                exchange -> exchange.getProposerId().equals(event.userId())
                        ? ExchangeChanged.Kind.PROPOSER_LEFT : ExchangeChanged.Kind.RECIPIENT_LEFT);
    }

    /** A deleted piece cannot be asked for. (One that is offered cannot be deleted.) */
    @EventListener
    void on(CollectibleDeletionRequested event) {
        cancelRequesting(event.collectibleId());
    }

    /** Once a sale completes, the piece is no longer the one who was asked's. */
    @EventListener
    void on(SaleChanged event) {
        if (event.kind() == SaleChanged.Kind.COMPLETED) cancelRequesting(event.collectibleId());
    }

    private void cancelRequesting(Long collectibleId) {
        cancellation.cancelStillPending(exchanges.findPendingRequesting(collectibleId),
                exchange -> ExchangeChanged.Kind.PIECE_UNAVAILABLE);
    }
}
