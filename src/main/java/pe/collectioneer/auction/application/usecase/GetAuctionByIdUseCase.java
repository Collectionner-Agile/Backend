package pe.collectioneer.auction.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.application.dto.AuctionResponse;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;

import java.util.HashMap;
import java.util.Map;

@Service
public class GetAuctionByIdUseCase {

    private final AuctionRepositoryPort auctionRepository;
    private final CollectibleRepositoryPort collectibleRepository;
    private final UserRepositoryPort userRepository;

    public GetAuctionByIdUseCase(
            AuctionRepositoryPort auctionRepository,
            CollectibleRepositoryPort collectibleRepository,
            UserRepositoryPort userRepository) {
        this.auctionRepository = auctionRepository;
        this.collectibleRepository = collectibleRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public AuctionResponse execute(Long id) {
        Auction auction = auctionRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Subasta", id));

        String auctioneerName = userRepository.findById(auction.getAuctioneerId())
                .map(u -> u.getUsername())
                .orElse("collector_" + auction.getAuctioneerId());

        String collectibleName = "Pieza #" + auction.getCollectibleId();
        String collectibleImage = null;

        var colOpt = collectibleRepository.findById(auction.getCollectibleId());
        if (colOpt.isPresent()) {
            collectibleName = colOpt.get().getName();
            collectibleImage = colOpt.get().getPrimaryImageUrl();
        }

        Map<Long, String> bidderNames = new HashMap<>();
        auction.getBids().forEach(b ->
                bidderNames.computeIfAbsent(b.getBidderId(), bidderId ->
                        userRepository.findById(bidderId).map(u -> u.getUsername()).orElse("collector_" + bidderId)));

        return AuctionResponse.fromDomain(auction, auctioneerName, collectibleName, collectibleImage, bidderNames);
    }
}
