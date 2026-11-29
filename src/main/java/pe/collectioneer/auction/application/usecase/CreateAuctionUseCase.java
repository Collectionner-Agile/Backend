package pe.collectioneer.auction.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.application.dto.AuctionResponse;
import pe.collectioneer.auction.application.dto.CreateAuctionRequest;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.time.Instant;
import java.util.Map;

@Service
public class CreateAuctionUseCase {

    private final AuctionRepositoryPort auctionRepository;
    private final CollectibleRepositoryPort collectibleRepository;
    private final UserRepositoryPort userRepository;

    public CreateAuctionUseCase(
            AuctionRepositoryPort auctionRepository,
            CollectibleRepositoryPort collectibleRepository,
            UserRepositoryPort userRepository) {
        this.auctionRepository = auctionRepository;
        this.collectibleRepository = collectibleRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public AuctionResponse execute(CreateAuctionRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        CollectibleItem collectible = collectibleRepository.findByIdForUpdate(request.collectibleId())
                .orElseThrow(() -> new EntityNotFoundException("Coleccionable", request.collectibleId()));

        if (!collectible.getOwnerId().equals(currentUserId)) {
            throw new UnauthorizedOperationException("Solo el custodio propietario puede iniciar una subasta de esta pieza.");
        }

        Long communityId = request.communityId() != null
                ? request.communityId()
                : (collectible.getCommunityId() != null ? collectible.getCommunityId() : 1L);

        Instant deadline = request.deadline() != null
                ? request.deadline()
                : (request.durationHours() != null
                        ? java.time.Instant.now().plus(request.durationHours(), java.time.temporal.ChronoUnit.HOURS)
                        : java.time.Instant.now().plus(24, java.time.temporal.ChronoUnit.HOURS));

        Auction newAuction = Auction.createNew(
                collectible.getId(),
                communityId,
                currentUserId,
                request.startingPrice(),
                deadline
        );

        Auction savedAuction = auctionRepository.save(newAuction);

        // Update collectible status
        collectible.linkToAuction(savedAuction.getId());
        collectibleRepository.save(collectible);

        String auctioneerName = userRepository.findById(currentUserId)
                .map(u -> u.getUsername())
                .orElse("collector_" + currentUserId);

        return AuctionResponse.fromDomain(
                savedAuction,
                auctioneerName,
                collectible.getName(),
                collectible.getPrimaryImageUrl(),
                Map.of()
        );
    }
}
