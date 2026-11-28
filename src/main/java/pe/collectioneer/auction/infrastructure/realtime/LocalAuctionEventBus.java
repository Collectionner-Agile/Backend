package pe.collectioneer.auction.infrastructure.realtime;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import pe.collectioneer.auction.domain.model.AuctionLiveEvent;
import pe.collectioneer.auction.domain.repository.AuctionEventBusPort;

/**
 * Single-instance bus (default): events go straight to this instance's streams. With more than
 * one instance behind a load balancer use {@code realtime.broker=postgres}, or clients connected
 * to another instance would miss events until they refresh.
 */
@Component
@ConditionalOnProperty(name = "realtime.broker", havingValue = "local", matchIfMissing = true)
public class LocalAuctionEventBus implements AuctionEventBusPort {

    private final AuctionStreamHub hub;

    public LocalAuctionEventBus(AuctionStreamHub hub) {
        this.hub = hub;
    }

    @Override
    public void publish(AuctionLiveEvent event) {
        hub.deliver(event);
    }
}
