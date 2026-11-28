package pe.collectioneer.auction.application.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import pe.collectioneer.auction.domain.model.AuctionLiveEvent;
import pe.collectioneer.auction.domain.repository.AuctionEventBusPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.AuctionCancelled;
import pe.collectioneer.shared.domain.AuctionClosed;
import pe.collectioneer.shared.domain.BidPlaced;

/**
 * Turns committed auction changes into live events. Only after commit: a bid that rolls back is
 * never announced. Failures are logged and never affect the bid or the settlement.
 */
@Service
public class AuctionLiveEvents {

    private static final Logger log = LoggerFactory.getLogger(AuctionLiveEvents.class);

    private final AuctionEventBusPort bus;
    private final UserRepositoryPort users;

    public AuctionLiveEvents(AuctionEventBusPort bus, UserRepositoryPort users) {
        this.bus = bus;
        this.users = users;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onBid(BidPlaced event) {
        publish(AuctionLiveEvent.bid(event.auctionId(), event.amount(), event.bidCount(), event.bidderName(),
                event.placedAt(), event.deadline()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onClosed(AuctionClosed event) {
        String winner = event.winnerId() == null ? null
                : users.findById(event.winnerId()).map(u -> u.getUsername()).orElse("collector_" + event.winnerId());
        publish(AuctionLiveEvent.closed(event.auctionId(), event.sold(), winner, event.winningBid(), event.closedAt()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onCancelled(AuctionCancelled event) {
        publish(AuctionLiveEvent.cancelled(event.auctionId()));
    }

    private void publish(AuctionLiveEvent event) {
        try {
            bus.publish(event);
        } catch (RuntimeException ex) {
            log.warn("Live event {} for auction {} not published: {}", event.type(), event.auctionId(),
                    ex.getClass().getSimpleName());
        }
    }
}
