package pe.collectioneer.auction.application.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Settles every auction whose deadline has passed, a batch at a time, each in its own
 * transaction so one failure does not hold back the rest. Anything not settled in this run (a
 * concurrent bid, a database hiccup) is still open and expired, so the next run picks it up.
 */
@Service
public class CloseExpiredAuctionsUseCase {

    private static final Logger log = LoggerFactory.getLogger(CloseExpiredAuctionsUseCase.class);
    static final int BATCH = 50;

    private final AuctionRepositoryPort auctionRepository;
    private final SettleAuctionUseCase settlement;
    private final Clock clock;

    public record Run(int due, int settled, int retryLater) {
    }

    @org.springframework.beans.factory.annotation.Autowired
    public CloseExpiredAuctionsUseCase(AuctionRepositoryPort auctionRepository, SettleAuctionUseCase settlement) {
        this(auctionRepository, settlement, Clock.systemUTC());
    }

    CloseExpiredAuctionsUseCase(AuctionRepositoryPort auctionRepository, SettleAuctionUseCase settlement, Clock clock) {
        this.auctionRepository = auctionRepository;
        this.settlement = settlement;
        this.clock = clock;
    }

    public Run run() {
        Instant now = Instant.now(clock);
        List<Long> due = auctionRepository.findExpiredOpenIds(now, BATCH);
        int settled = 0, retryLater = 0;
        for (Long id : due) {
            try {
                if (settlement.settle(id, now).isPresent()) settled++;
            } catch (OptimisticLockingFailureException ex) {
                retryLater++;
                log.info("Auction {} changed while settling; retrying on the next run", id);
            } catch (RuntimeException ex) {
                retryLater++;
                log.warn("Auction {} could not be settled: {}", id, ex.getClass().getSimpleName());
            }
        }
        if (!due.isEmpty()) log.info("Auction settlement: due={} settled={} retryLater={}", due.size(), settled, retryLater);
        return new Run(due.size(), settled, retryLater);
    }
}
