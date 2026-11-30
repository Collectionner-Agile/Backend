package pe.collectioneer.community.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.community.application.dto.FeedItemResponse;
import pe.collectioneer.community.domain.model.Community;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.sales.domain.model.Sale;
import pe.collectioneer.sales.domain.repository.SaleRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.social.domain.model.Post;
import pe.collectioneer.social.domain.repository.PostRepositoryPort;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class GetCommunityFeedUseCase {

    private final CommunityRepositoryPort communityRepository;
    private final CollectibleRepositoryPort collectibleRepository;
    private final AuctionRepositoryPort auctionRepository;
    private final PostRepositoryPort postRepository;
    private final UserRepositoryPort userRepository;
    private final SaleRepositoryPort saleRepository;

    public GetCommunityFeedUseCase(
            CommunityRepositoryPort communityRepository,
            CollectibleRepositoryPort collectibleRepository,
            AuctionRepositoryPort auctionRepository,
            PostRepositoryPort postRepository,
            UserRepositoryPort userRepository,
            SaleRepositoryPort saleRepository) {
        this.communityRepository = communityRepository;
        this.collectibleRepository = collectibleRepository;
        this.auctionRepository = auctionRepository;
        this.postRepository = postRepository;
        this.userRepository = userRepository;
        this.saleRepository = saleRepository;
    }

    @Transactional(readOnly = true)
    public List<FeedItemResponse> execute(Long communityId, String query) {
        Community community = communityRepository.findById(communityId)
                .orElseThrow(() -> new EntityNotFoundException("Comunidad", communityId));

        List<FeedItemResponse> items = new ArrayList<>();
        Map<Long, String> userNames = new HashMap<>();

        // 1. Posts in this community
        List<Post> posts = postRepository.findByCommunityId(communityId);
        for (Post p : posts) {
            String username = userNames.computeIfAbsent(p.getAuthorId(), id ->
                    userRepository.findById(id).map(u -> u.getUsername()).orElse("collector_" + id));

            items.add(new FeedItemResponse(
                    p.getId(),
                    p.getTitle(),
                    p.getContent(),
                    p.getCreatedAt() != null ? p.getCreatedAt().toString() : null,
                    username,
                    p.getAuthorId(),
                    community.getId(),
                    community.getName(),
                    "post",
                    null,
                    null,
                    null,
                    null
            ));
        }

        // 2. Collectibles in this community. An item's id is what a client opens: the auction's id
        // for "auction", the piece's otherwise; its value is the price that goes with that.
        Set<Long> shownInTheirAuction = new HashSet<>();
        List<CollectibleItem> collectibles = collectibleRepository.findByCommunityId(communityId);
        for (CollectibleItem c : collectibles) {
            String username = userNames.computeIfAbsent(c.getOwnerId(), id ->
                    userRepository.findById(id).map(u -> u.getUsername()).orElse("collector_" + id));

            String itemType = "collectible";
            Long targetId = c.getId();
            BigDecimal shownValue = c.getValue();
            Boolean auctionOpen = null;
            if (c.getActiveSaleId() != null) {
                itemType = "sale";
                shownValue = saleRepository.findById(c.getActiveSaleId()).map(Sale::getPrice).orElse(shownValue);
            } else if (c.getActiveAuctionId() != null) {
                itemType = "auction";
                targetId = c.getActiveAuctionId();
                Optional<Auction> running = auctionRepository.findById(targetId);
                shownValue = running.map(Auction::getCurrentHighestBid).orElse(shownValue);
                auctionOpen = running.map(a -> a.acceptsBidsAt(Instant.now())).orElse(false);
                shownInTheirAuction.add(c.getId());
            }

            items.add(new FeedItemResponse(
                    targetId,
                    c.getName(),
                    c.getDescription(),
                    c.getCreatedAt() != null ? c.getCreatedAt().toString() : null,
                    username,
                    c.getOwnerId(),
                    community.getId(),
                    community.getName(),
                    itemType,
                    c.getPrimaryImageUrl(),
                    shownValue,
                    c.getRatingStats().averageRating(),
                    auctionOpen
            ));
        }

        // 3. Auctions in this community
        List<Auction> auctions = auctionRepository.findByCommunityId(communityId);
        for (Auction a : auctions) {
            // A piece already shown in its running auction brings none of its other auctions.
            if (!shownInTheirAuction.contains(a.getCollectibleId())) {
                String username = userNames.computeIfAbsent(a.getAuctioneerId(), id ->
                        userRepository.findById(id).map(u -> u.getUsername()).orElse("collector_" + id));

                String title = "Subasta de Lote #" + a.getId();
                String desc = "Subasta con precio actual de S/ " + a.getCurrentHighestBid();
                String img = null;

                var colOpt = collectibleRepository.findById(a.getCollectibleId());
                if (colOpt.isPresent()) {
                    title = colOpt.get().getName();
                    desc = colOpt.get().getDescription();
                    img = colOpt.get().getPrimaryImageUrl();
                }

                items.add(new FeedItemResponse(
                        a.getId(),
                        title,
                        desc,
                        a.getCreatedAt() != null ? a.getCreatedAt().toString() : null,
                        username,
                        a.getAuctioneerId(),
                        community.getId(),
                        community.getName(),
                        "auction",
                        img,
                        a.getCurrentHighestBid(),
                        null,
                        a.acceptsBidsAt(Instant.now())
                ));
            }
        }

        // Sort chronologically descending
        items.sort(Comparator.comparing(FeedItemResponse::createdAt, Comparator.nullsLast(Comparator.reverseOrder())));

        // Optional query filter
        if (query != null && !query.isBlank()) {
            String q = query.trim().toLowerCase();
            return items.stream()
                    .filter(i -> (i.title() != null && i.title().toLowerCase().contains(q)) ||
                            (i.description() != null && i.description().toLowerCase().contains(q)))
                    .toList();
        }

        return items;
    }
}
