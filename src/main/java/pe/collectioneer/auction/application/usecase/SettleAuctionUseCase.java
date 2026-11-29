package pe.collectioneer.auction.application.usecase;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.model.AuctionOutcome;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.shared.domain.AuctionClosed;

import java.time.Instant;
import java.util.Optional;

/**
 * Closes one expired auction and fixes its result, in its own transaction. A bid committed at the
 * same moment bumps the auction's version, so the save fails with an optimistic-locking error
 * and the auction is settled on the next run with that bid included; two instances settling the
 * same auction collide the same way, and only one wins.
 *
 * <p>Sold: the sales module turns the piece's link into a sale reserved for the winner, in this
 * same transaction. Unsold: the piece is released and the owner can list it again.
 */
@Service
public class SettleAuctionUseCase {

    private final AuctionRepositoryPort auctionRepository;
    private final CollectibleRepositoryPort collectibleRepository;
    private final ApplicationEventPublisher events;

    public SettleAuctionUseCase(
            AuctionRepositoryPort auctionRepository,
            CollectibleRepositoryPort collectibleRepository,
            ApplicationEventPublisher events) {
        this.auctionRepository = auctionRepository;
        this.collectibleRepository = collectibleRepository;
        this.events = events;
    }

    @Transactional
    public Optional<AuctionClosed> settle(Long auctionId, Instant now) {
        Optional<Auction> found = auctionRepository.findById(auctionId);
        if (found.isEmpty()) return Optional.empty();
        Auction auction = found.get();
        if (!auction.isOpen() || !now.isAfter(auction.getDeadline())) return Optional.empty();

        AuctionOutcome outcome = auction.settle(now);
        auctionRepository.save(auction);
        if (outcome == AuctionOutcome.UNSOLD) {
            collectibleRepository.findByIdForUpdate(auction.getCollectibleId()).ifPresent(item -> {
                if (auction.getId().equals(item.getActiveAuctionId())) {
                    item.unlinkFromAuction();
                    collectibleRepository.save(item);
                }
            });
        }
        AuctionClosed closed = new AuctionClosed(auction.getId(), auction.getCollectibleId(), auction.getAuctioneerId(),
                auction.getWinnerId(), auction.getWinningBid(), auction.bidderIds(), auction.getClosedAt());
        // The handover listens within this transaction; AFTER_COMMIT listeners only hear it if this commits.
        events.publishEvent(closed);
        return Optional.of(closed);
    }
}
