package pe.collectioneer.auction.domain.repository;

import pe.collectioneer.auction.domain.model.Auction;

import java.util.List;
import java.util.Optional;

public interface AuctionRepositoryPort {
    Auction save(Auction auction);
    Optional<Auction> findById(Long id);
    List<Auction> findAll();
    List<Auction> findOpenAuctions();
    List<Auction> findByAuctioneerId(Long auctioneerId);
    List<Auction> findByCommunityId(Long communityId);
    Optional<Auction> findByCollectibleId(Long collectibleId);
    void deleteById(Long id);
}
