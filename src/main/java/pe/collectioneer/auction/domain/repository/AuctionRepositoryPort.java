package pe.collectioneer.auction.domain.repository;

import pe.collectioneer.auction.domain.model.Auction;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AuctionRepositoryPort {
    Auction save(Auction auction);
    Optional<Auction> findById(Long id);
    /** Cheap existence check (no bids loaded). */
    default boolean exists(Long id) {
        return findById(id).isPresent();
    }
    List<Auction> findAll();
    List<Auction> findOpenAuctions();
    /** Ids of up to {@code limit} auctions still open after their deadline, oldest deadline first. */
    List<Long> findExpiredOpenIds(Instant now, int limit);
    /**
     * One page of auctions: {@code open} (taking bids, closing soonest first), {@code closed}
     * (deadline passed, most recent first) or {@code all} (newest first).
     */
    pe.collectioneer.shared.domain.PageResult<Auction> page(String status, Long communityId, Instant now, int page, int size);
    /** Auctions the user has bid on, latest deadline first. */
    List<Auction> findByBidderId(Long bidderId);
    List<Auction> findByAuctioneerId(Long auctioneerId);
    List<Auction> findByCommunityId(Long communityId);
    Optional<Auction> findByCollectibleId(Long collectibleId);
    /** Whether any auction, open or closed, was ever opened for the piece. */
    boolean existsByCollectibleId(Long collectibleId);
    void deleteById(Long id);
}
