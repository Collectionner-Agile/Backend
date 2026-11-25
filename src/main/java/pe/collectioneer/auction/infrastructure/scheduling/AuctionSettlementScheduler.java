package pe.collectioneer.auction.infrastructure.scheduling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pe.collectioneer.auction.application.usecase.CloseExpiredAuctionsUseCase;

/**
 * Closes expired auctions every minute (auctions.settlement.poll-ms). Safe with several instances:
 * settling is guarded by the auction's optimistic lock.
 */
@Component
@ConditionalOnProperty(name = "auctions.settlement.enabled", havingValue = "true", matchIfMissing = true)
public class AuctionSettlementScheduler {

    private static final Logger log = LoggerFactory.getLogger(AuctionSettlementScheduler.class);

    private final CloseExpiredAuctionsUseCase closer;

    public AuctionSettlementScheduler(CloseExpiredAuctionsUseCase closer) {
        this.closer = closer;
    }

    @Scheduled(initialDelayString = "${auctions.settlement.initial-delay-ms:30000}",
            fixedDelayString = "${auctions.settlement.poll-ms:60000}")
    public void run() {
        try {
            closer.run();
        } catch (RuntimeException ex) {
            log.warn("Auction settlement run failed: {}", ex.getClass().getSimpleName());
        }
    }
}
