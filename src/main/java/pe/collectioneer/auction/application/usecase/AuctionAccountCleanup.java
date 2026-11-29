package pe.collectioneer.auction.application.usecase;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.shared.domain.AuctionCancelled;
import pe.collectioneer.shared.domain.UserAccountDeletionRequested;

/**
 * Cancels the open auctions of an account that is going away. {@code DeleteUserAccountUseCase} has
 * already refused if any of them has bids; one that receives a bid meanwhile fails the version
 * check on delete, which aborts the whole deletion. Runs inside the deletion transaction.
 */
@Component
class AuctionAccountCleanup {

    private final AuctionRepositoryPort auctions;
    private final CollectibleRepositoryPort collectibles;
    private final ApplicationEventPublisher events;

    AuctionAccountCleanup(AuctionRepositoryPort auctions, CollectibleRepositoryPort collectibles,
                          ApplicationEventPublisher events) {
        this.auctions = auctions;
        this.collectibles = collectibles;
        this.events = events;
    }

    @EventListener
    void on(UserAccountDeletionRequested event) {
        for (Auction auction : auctions.findByAuctioneerId(event.userId())) {
            if (!auction.isOpen() || auction.getBidCount() > 0) continue;
            collectibles.findByIdForUpdate(auction.getCollectibleId()).ifPresent(piece -> {
                if (auction.getId().equals(piece.getActiveAuctionId())) {
                    piece.unlinkFromAuction();
                    collectibles.save(piece);
                }
            });
            auctions.deleteById(auction.getId());
            events.publishEvent(new AuctionCancelled(auction.getId()));
        }
    }
}
