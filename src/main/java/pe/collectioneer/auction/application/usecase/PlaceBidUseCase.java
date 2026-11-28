package pe.collectioneer.auction.application.usecase;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.application.dto.BidResponse;
import pe.collectioneer.auction.application.dto.PostBidRequest;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.model.Bid;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.auction.domain.repository.BidRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.BidPlaced;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.time.Instant;

@Service
public class PlaceBidUseCase {

    private final AuctionRepositoryPort auctionRepository;
    private final BidRepositoryPort bidRepository;
    private final UserRepositoryPort userRepository;
    private final ApplicationEventPublisher events;

    public PlaceBidUseCase(
            AuctionRepositoryPort auctionRepository,
            BidRepositoryPort bidRepository,
            UserRepositoryPort userRepository) {
        this(auctionRepository, bidRepository, userRepository, null);
    }

    @Autowired
    public PlaceBidUseCase(
            AuctionRepositoryPort auctionRepository,
            BidRepositoryPort bidRepository,
            UserRepositoryPort userRepository,
            ApplicationEventPublisher events) {
        this.auctionRepository = auctionRepository;
        this.bidRepository = bidRepository;
        this.userRepository = userRepository;
        this.events = events;
    }

    @Transactional
    public BidResponse execute(PostBidRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Auction auction = auctionRepository.findById(request.auctionId())
                .orElseThrow(() -> new EntityNotFoundException("Subasta", request.auctionId()));

        Instant now = Instant.now();
        // Bids only go up, so the newest one is the current leader.
        Long previousLeader = auction.getBids().isEmpty() ? null : auction.getBids().get(0).getBidderId();
        Bid newBid = auction.placeBid(currentUserId, request.amount(), now);

        Auction updatedAuction = auctionRepository.save(auction);
        Bid savedBid = bidRepository.save(newBid);

        String bidderName = userRepository.findById(currentUserId)
                .map(u -> u.getUsername())
                .orElse("collector_" + currentUserId);

        if (events != null) {
            // Notifications and the live stream act once this commits.
            events.publishEvent(new BidPlaced(auction.getId(), auction.getCollectibleId(), auction.getAuctioneerId(),
                    currentUserId, request.amount(), previousLeader, auction.getBidCount(), bidderName,
                    savedBid.getCreatedAt() != null ? savedBid.getCreatedAt() : now, auction.getDeadline()));
        }

        return BidResponse.fromDomain(savedBid, bidderName);
    }
}
