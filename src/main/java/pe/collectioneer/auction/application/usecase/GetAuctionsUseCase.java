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
        List<Auction> auctions = auctionRepository.findAll();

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
