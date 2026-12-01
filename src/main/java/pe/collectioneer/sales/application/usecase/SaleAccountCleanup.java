package pe.collectioneer.sales.application.usecase;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.sales.domain.model.Sale;
import pe.collectioneer.sales.domain.model.SaleStatus;
import pe.collectioneer.sales.domain.repository.SaleRepositoryPort;
import pe.collectioneer.shared.domain.SaleChanged;
import pe.collectioneer.shared.domain.UserAccountDeletionRequested;

import java.time.Instant;

/**
 * Before an account goes, its open sales are cancelled and their pieces released, so no piece stays
 * reserved for a buyer who no longer exists. Runs inside the deletion transaction: if the deletion
 * fails, the sales stay as they were.
 */
@Component
class SaleAccountCleanup {

    private final SaleRepositoryPort sales;
    private final CollectibleRepositoryPort collectibles;
    private final ApplicationEventPublisher events;

    SaleAccountCleanup(SaleRepositoryPort sales, CollectibleRepositoryPort collectibles,
                       ApplicationEventPublisher events) {
        this.sales = sales;
        this.collectibles = collectibles;
        this.events = events;
    }

    @EventListener
    void on(UserAccountDeletionRequested event) {
        Instant now = Instant.now();
        for (Sale sale : sales.findOpenInvolving(event.userId())) {
            boolean wasReserved = sale.getStatus() == SaleStatus.RESERVED;
            sale.forceCancel(event.userId(), now);
            Sale saved = sales.save(sale);
            if (wasReserved) {
                // The other side is waiting on this piece; they are told once the deletion commits.
                events.publishEvent(new SaleChanged(SaleChanged.Kind.ACCOUNT_CLOSED, saved.getId(),
                        saved.getCollectibleId(), saved.getSellerId(), saved.getBuyerId(), saved.getPrice(),
                        event.userId()));
            }
            collectibles.findByIdForUpdate(saved.getCollectibleId()).ifPresent(piece -> {
                if (saved.getId().equals(piece.getActiveSaleId())) {
                    piece.unlinkFromSale(saved.getId());
                    collectibles.save(piece);
                }
            });
        }
    }
}
