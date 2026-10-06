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

    List<AuctionJpaEntity> findByCommunityId(Long communityId);

    Optional<AuctionJpaEntity> findByCollectibleId(Long collectibleId);
}
