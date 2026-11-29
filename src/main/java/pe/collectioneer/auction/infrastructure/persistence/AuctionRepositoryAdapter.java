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

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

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
    public boolean exists(Long id) {
        return auctionRepo.existsById(id);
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
    public boolean existsByCollectibleId(Long collectibleId) {
        return auctionRepo.existsByCollectibleId(collectibleId);
    }

    @Override
    public pe.collectioneer.shared.domain.PageResult<Auction> page(String status, Long communityId, Instant now, int page, int size) {
        String where = switch (status) {
            case "open" -> "a.isOpen = true AND a.deadline > :now";
            case "closed" -> "(a.isOpen = false OR a.deadline <= :now)";
            default -> "1 = 1";
        };
        String order = switch (status) {
            case "open" -> " ORDER BY a.deadline ASC, a.id ASC";
            case "closed" -> " ORDER BY a.deadline DESC, a.id DESC";
            default -> " ORDER BY a.createdAt DESC, a.id DESC";
        };
        var query = entityManager.createQuery("SELECT a FROM AuctionJpaEntity a WHERE " + where
                + (communityId == null ? "" : " AND a.communityId = :communityId") + order, AuctionJpaEntity.class);
        if (!"all".equals(status)) query.setParameter("now", now);
        if (communityId != null) query.setParameter("communityId", communityId);
        List<AuctionJpaEntity> rows = query.setFirstResult(page * size).setMaxResults(size + 1).getResultList();
        List<Auction> items = rows.stream().limit(size).map(this::toDomain).toList();
        return new pe.collectioneer.shared.domain.PageResult<>(items, page, size, rows.size() > size);
    }

    @Override
    public List<Long> findExpiredOpenIds(Instant now, int limit) {
        return auctionRepo.findExpiredOpenIds(now, org.springframework.data.domain.PageRequest.of(0, limit));
    }

    @Override
    public List<Auction> findByBidderId(Long bidderId) {
        return auctionRepo.findByBidderId(bidderId).stream().map(this::toDomain).toList();
    }

    @Override
    public void deleteById(Long id) {
        auctionRepo.deleteById(id);
    }

    private AuctionJpaEntity toEntity(Auction domain) {
        AuctionJpaEntity entity = new AuctionJpaEntity(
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
        entity.settlement(domain.getClosedAt(), domain.getWinnerId(), domain.getWinningBid());
        return entity;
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
                entity.getUpdatedAt(),
                entity.getClosedAt(),
                entity.getWinnerId(),
                entity.getWinningBid()
        );
    }
}
