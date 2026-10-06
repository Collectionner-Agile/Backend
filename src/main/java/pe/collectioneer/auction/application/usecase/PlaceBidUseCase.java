package pe.collectioneer.auction.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.application.dto.BidResponse;
import pe.collectioneer.auction.application.dto.PostBidRequest;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.model.Bid;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.auction.domain.repository.BidRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.time.Instant;

@Service
public class PlaceBidUseCase {

    private final AuctionRepositoryPort auctionRepository;
    private final BidRepositoryPort bidRepository;
    private final UserRepositoryPort userRepository;

    public PlaceBidUseCase(
            AuctionRepositoryPort auctionRepository,
            BidRepositoryPort bidRepository,
            UserRepositoryPort userRepository) {
        this.auctionRepository = auctionRepository;
        this.bidRepository = bidRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public BidResponse execute(PostBidRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Auction auction = auctionRepository.findById(request.auctionId())
                .orElseThrow(() -> new EntityNotFoundException("Subasta", request.auctionId()));

        Instant now = Instant.now();
        Bid newBid = auction.placeBid(currentUserId, request.amount(), now);

        Auction updatedAuction = auctionRepository.save(auction);
        Bid savedBid = bidRepository.save(newBid);

        String bidderName = userRepository.findById(currentUserId)
                .map(u -> u.getUsername())
                .orElse("collector_" + currentUserId);

        return BidResponse.fromDomain(savedBid, bidderName);
    }
}
