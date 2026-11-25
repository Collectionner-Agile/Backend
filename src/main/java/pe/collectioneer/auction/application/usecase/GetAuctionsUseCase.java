package pe.collectioneer.auction.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.application.dto.AuctionResponse;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class GetAuctionsUseCase {

    private final AuctionRepositoryPort auctionRepository;
    private final CollectibleRepositoryPort collectibleRepository;
    private final UserRepositoryPort userRepository;

    public GetAuctionsUseCase(
            AuctionRepositoryPort auctionRepository,
            CollectibleRepositoryPort collectibleRepository,
            UserRepositoryPort userRepository) {
        this.auctionRepository = auctionRepository;
        this.collectibleRepository = collectibleRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<AuctionResponse> execute() {
        return toResponses(auctionRepository.findAll());
    }

    /**
     * The current user's auctions: {@code bidder} (they bid on, latest deadline first),
     * {@code seller} (they created) or {@code won} (settled with them as winner).
     */
    @Transactional(readOnly = true)
    public List<AuctionResponse> mine(Long userId, String role) {
        List<Auction> auctions = switch (role == null ? "bidder" : role) {
            case "bidder" -> auctionRepository.findByBidderId(userId);
            case "seller" -> auctionRepository.findByAuctioneerId(userId);
            case "won" -> auctionRepository.findByBidderId(userId).stream()
                    .filter(a -> userId.equals(a.getWinnerId()))
                    .toList();
            default -> throw new pe.collectioneer.shared.domain.BusinessRuleValidationException(
                    "role debe ser bidder, seller o won.", "INVALID_AUCTION_ROLE");
        };
        return toResponses(auctions);
    }

    /** One page of auctions by status (open, closed or all), optionally of one community. */
    @Transactional(readOnly = true)
    public pe.collectioneer.shared.domain.PageResult<AuctionResponse> page(String status, Long communityId, int page, int size) {
        pe.collectioneer.shared.domain.PageResult.bounds(page, size);
        String normalized = status == null ? "open" : status.trim().toLowerCase(java.util.Locale.ROOT);
        if (!java.util.Set.of("open", "closed", "all").contains(normalized)) {
            throw new pe.collectioneer.shared.domain.BusinessRuleValidationException(
                    "status debe ser open, closed o all.", "INVALID_AUCTION_STATUS");
        }
        var found = auctionRepository.page(normalized, communityId, java.time.Instant.now(), page, size);
        return new pe.collectioneer.shared.domain.PageResult<>(toResponses(found.items()), found.page(), found.size(), found.hasNext());
    }

    private List<AuctionResponse> toResponses(List<Auction> auctions) {
        Map<Long, String> userNames = new HashMap<>();
        Map<Long, String> collectibleNames = new HashMap<>();
        Map<Long, String> collectibleImages = new HashMap<>();

        for (Auction a : auctions) {
            userNames.computeIfAbsent(a.getAuctioneerId(), id ->
                    userRepository.findById(id).map(u -> u.getUsername()).orElse("collector_" + id));

            collectibleRepository.findById(a.getCollectibleId()).ifPresent(c -> {
                collectibleNames.put(c.getId(), c.getName());
                collectibleImages.put(c.getId(), c.getPrimaryImageUrl());
            });

            a.getBids().forEach(b ->
                    userNames.computeIfAbsent(b.getBidderId(), id ->
                            userRepository.findById(id).map(u -> u.getUsername()).orElse("collector_" + id)));
        }

        return auctions.stream()
                .map(a -> AuctionResponse.fromDomain(
                        a,
                        userNames.get(a.getAuctioneerId()),
                        collectibleNames.get(a.getCollectibleId()),
                        collectibleImages.get(a.getCollectibleId()),
                        userNames
                ))
                .toList();
    }
}
