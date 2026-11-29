package pe.collectioneer.auction.application.usecase;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.shared.domain.AuctionCancelled;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class CancelAuctionUseCase {

    private final AuctionRepositoryPort auctionRepository;
    private final CollectibleRepositoryPort collectibleRepository;
    private final ApplicationEventPublisher events;

    public CancelAuctionUseCase(
            AuctionRepositoryPort auctionRepository,
            CollectibleRepositoryPort collectibleRepository,
            ApplicationEventPublisher events) {
        this.auctionRepository = auctionRepository;
        this.collectibleRepository = collectibleRepository;
        this.events = events;
    }

    @Transactional
    public void execute(Long auctionId) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Auction auction = auctionRepository.findById(auctionId)
                .orElseThrow(() -> new EntityNotFoundException("Subasta no encontrada con ID: " + auctionId));

        if (!auction.getAuctioneerId().equals(currentUserId)) {
            throw new AccessDeniedException("Solo el subastador propietario puede cancelar esta subasta.");
        }

        if (auction.getBidCount() > 0) {
            throw new BusinessRuleValidationException(
                    "No se puede cancelar o eliminar una subasta que ya cuenta con ofertas registradas.",
                    "AUCTION_HAS_BIDS"
            );
        }

        // Free the piece, unless it has moved on: an old auction can be deleted after relisting.
        collectibleRepository.findByIdForUpdate(auction.getCollectibleId()).ifPresent(item -> {
            if (auction.getId().equals(item.getActiveAuctionId())) {
                item.unlinkFromAuction();
                collectibleRepository.save(item);
            }
        });

        auctionRepository.deleteById(auctionId);
        // Anyone watching it live is told once this commits.
        events.publishEvent(new AuctionCancelled(auctionId));
    }
}
