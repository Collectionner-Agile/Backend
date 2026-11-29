package pe.collectioneer.auction.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataAuctionRepository extends JpaRepository<AuctionJpaEntity, Long> {

    @Query("SELECT a FROM AuctionJpaEntity a WHERE a.isOpen = true AND a.deadline > :now ORDER BY a.deadline ASC")
    List<AuctionJpaEntity> findActiveAuctions(Instant now);

    List<AuctionJpaEntity> findByAuctioneerId(Long auctioneerId);

    /** Open auctions past their deadline, oldest first: the settlement job's work. */
    @Query("SELECT a.id FROM AuctionJpaEntity a WHERE a.isOpen = true AND a.deadline < :now ORDER BY a.deadline ASC")
    List<Long> findExpiredOpenIds(Instant now, org.springframework.data.domain.Pageable page);

    @Query("SELECT a FROM AuctionJpaEntity a WHERE a.id IN "
            + "(SELECT b.auctionId FROM BidJpaEntity b WHERE b.bidderId = :bidderId) ORDER BY a.deadline DESC")
    List<AuctionJpaEntity> findByBidderId(Long bidderId);

    List<AuctionJpaEntity> findByCommunityId(Long communityId);

    Optional<AuctionJpaEntity> findByCollectibleId(Long collectibleId);

    boolean existsByCollectibleId(Long collectibleId);
}
