package pe.collectioneer.sales.application.usecase;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.sales.domain.model.Sale;
import pe.collectioneer.sales.domain.repository.SaleRepositoryPort;
import pe.collectioneer.shared.domain.AuctionClosed;

/**
 * A won auction continues as a sale already reserved for the winner, at the winning bid: the same
 * two confirmations hand the piece over, and either side can call it off before the first one.
 * Runs inside the settlement transaction, so an auction never closes without its handover.
 */
@Component
class AuctionHandover {

    private final SaleRepositoryPort sales;
    private final CollectibleRepositoryPort collectibles;

    AuctionHandover(SaleRepositoryPort sales, CollectibleRepositoryPort collectibles) {
        this.sales = sales;
        this.collectibles = collectibles;
    }

    @EventListener
    void on(AuctionClosed event) {
        if (!event.sold()) return;
        collectibles.findByIdForUpdate(event.collectibleId()).ifPresent(piece -> {
            if (!event.auctionId().equals(piece.getActiveAuctionId())) return;
            Sale sale = sales.save(Sale.reservedForAuctionWinner(event.collectibleId(), event.auctioneerId(),
                    event.winnerId(), event.winningBid(), event.closedAt()));
            piece.unlinkFromAuction();
            piece.linkToSale(sale.getId());
            collectibles.save(piece);
        });
    }
}
