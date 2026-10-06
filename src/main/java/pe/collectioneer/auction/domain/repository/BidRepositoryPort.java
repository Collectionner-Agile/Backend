package pe.collectioneer.auction.domain.repository;

import pe.collectioneer.auction.domain.model.Bid;

import java.util.List;

public interface BidRepositoryPort {
    Bid save(Bid bid);
    List<Bid> findByAuctionId(Long auctionId);
}
