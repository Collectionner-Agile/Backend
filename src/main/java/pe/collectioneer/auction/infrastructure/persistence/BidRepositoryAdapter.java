package pe.collectioneer.auction.infrastructure.persistence;

import org.springframework.stereotype.Component;
import pe.collectioneer.auction.domain.model.Bid;
import pe.collectioneer.auction.domain.repository.BidRepositoryPort;

import java.util.List;

@Component
public class BidRepositoryAdapter implements BidRepositoryPort {

    private final SpringDataBidRepository springDataRepo;

    public BidRepositoryAdapter(SpringDataBidRepository springDataRepo) {
        this.springDataRepo = springDataRepo;
    }

    @Override
    public Bid save(Bid bid) {
        BidJpaEntity entity = new BidJpaEntity(
                bid.getId(),
                bid.getAuctionId(),
                bid.getBidderId(),
                bid.getAmount(),
                bid.getCreatedAt()
        );
        BidJpaEntity saved = springDataRepo.save(entity);
        return new Bid(
                saved.getId(),
                saved.getAuctionId(),
                saved.getBidderId(),
                saved.getAmount(),
                saved.getCreatedAt()
        );
    }

    @Override
    public List<Bid> findByAuctionId(Long auctionId) {
        return springDataRepo.findByAuctionIdOrderByCreatedAtDesc(auctionId).stream()
                .map(e -> new Bid(
                        e.getId(),
                        e.getAuctionId(),
                        e.getBidderId(),
                        e.getAmount(),
                        e.getCreatedAt()
                ))
                .toList();
    }
}
