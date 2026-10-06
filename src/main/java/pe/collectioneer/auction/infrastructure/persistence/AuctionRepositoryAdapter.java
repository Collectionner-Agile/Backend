package pe.collectioneer.auction.infrastructure.persistence;

import org.springframework.stereotype.Component;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.model.Bid;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Component
public class AuctionRepositoryAdapter implements AuctionRepositoryPort {

    private final SpringDataAuctionRepository auctionRepo;
    private final SpringDataBidRepository bidRepo;

    public AuctionRepositoryAdapter(SpringDataAuctionRepository auctionRepo, SpringDataBidRepository bidRepo) {
        this.auctionRepo = auctionRepo;
        this.bidRepo = bidRepo;
    }

    @Override
    public Auction save(Auction auction) {
        AuctionJpaEntity entity = toEntity(auction);
        AuctionJpaEntity saved = auctionRepo.save(entity);
        return toDomain(saved);
    }

    @Override
    public Optional<Auction> findById(Long id) {
        return auctionRepo.findById(id).map(this::toDomain);
    }

    @Override
    public List<Auction> findAll() {
        return auctionRepo.findAll().stream().map(this::toDomain).toList();
    }

    @Override
    public List<Auction> findOpenAuctions() {
        return auctionRepo.findActiveAuctions(Instant.now()).stream().map(this::toDomain).toList();
    }

    @Override
    public List<Auction> findByAuctioneerId(Long auctioneerId) {
        return auctionRepo.findByAuctioneerId(auctioneerId).stream().map(this::toDomain).toList();
    }

    @Override
    public List<Auction> findByCommunityId(Long communityId) {
        return auctionRepo.findByCommunityId(communityId).stream().map(this::toDomain).toList();
    }

    @Override
    public Optional<Auction> findByCollectibleId(Long collectibleId) {
        return auctionRepo.findByCollectibleId(collectibleId).map(this::toDomain);
    }

    @Override
    public void deleteById(Long id) {
        auctionRepo.deleteById(id);
    }

    private AuctionJpaEntity toEntity(Auction domain) {
        return new AuctionJpaEntity(
                domain.getId(),
                domain.getCollectibleId(),
                domain.getCommunityId(),
                domain.getAuctioneerId(),
                domain.getStartingPrice(),
                domain.getCurrentHighestBid(),
                domain.getBidCount(),
                domain.getDeadline(),
                domain.isOpen(),
                domain.getVersion(),
                domain.getCreatedAt(),
                domain.getUpdatedAt()
        );
    }

    private Auction toDomain(AuctionJpaEntity entity) {
        List<Bid> bids = bidRepo.findByAuctionIdOrderByCreatedAtDesc(entity.getId()).stream()
                .map(b -> new Bid(
                        b.getId(),
                        b.getAuctionId(),
                        b.getBidderId(),
                        b.getAmount(),
                        b.getCreatedAt()
                ))
                .toList();

        return new Auction(
                entity.getId(),
                entity.getCollectibleId(),
                entity.getCommunityId(),
                entity.getAuctioneerId(),
                entity.getStartingPrice(),
                entity.getCurrentHighestBid(),
                entity.getBidCount(),
                entity.getDeadline(),
                entity.isOpen(),
                entity.getVersion(),
                bids,
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
