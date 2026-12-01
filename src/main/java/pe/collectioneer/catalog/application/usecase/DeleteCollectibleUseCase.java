package pe.collectioneer.catalog.application.usecase;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.model.MediaAsset;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.catalog.domain.repository.MediaAssetRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.CollectibleDeletionRequested;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.MediaStoragePort;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;
import pe.collectioneer.shared.infrastructure.storage.AfterTransaction;


@Service
public class DeleteCollectibleUseCase {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(DeleteCollectibleUseCase.class);

    private final CollectibleRepositoryPort collectibleRepository;
    private final MediaAssetRepositoryPort mediaRepository;
    private final MediaStoragePort storage;
    private final AuctionRepositoryPort auctionRepository;
    private final ApplicationEventPublisher events;

    public DeleteCollectibleUseCase(
            CollectibleRepositoryPort collectibleRepository,
            MediaAssetRepositoryPort mediaRepository,
            MediaStoragePort storage,
            AuctionRepositoryPort auctionRepository,
            ApplicationEventPublisher events) {
        this.collectibleRepository = collectibleRepository;
        this.mediaRepository = mediaRepository;
        this.storage = storage;
        this.auctionRepository = auctionRepository;
        this.events = events;
    }

    @Transactional
    public void execute(Long id) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        CollectibleItem item = collectibleRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new EntityNotFoundException("Pieza de colección no encontrada con ID: " + id));

        // Ownership check - prevent IDOR
        if (!item.getOwnerId().equals(currentUserId)) {
            throw new AccessDeniedException("No tienes permisos para eliminar este coleccionable.");
        }

        // Business rule: Cannot delete if linked to active auction
        if (item.isLinkedToProcess() || item.getActiveAuctionId() != null) {
            throw new BusinessRuleValidationException(
                    "No se puede eliminar una pieza vinculada a una subasta, venta o intercambio en curso.",
                    "CANNOT_DELETE_ACTIVE_AUCTION_COLLECTIBLE"
            );
        }

        if (auctionRepository.existsByCollectibleId(id)) {
            throw new BusinessRuleValidationException(
                    "No se puede eliminar una pieza que tuvo una subasta: su historial se conserva.",
                    "PIECE_HAS_AUCTION_HISTORY"
            );
        }

        // Whatever still waits for this piece (proposals asking for it) is closed in this transaction.
        events.publishEvent(new CollectibleDeletionRequested(id));

        // Photo rows go with the piece (ON DELETE CASCADE); their files only once that is committed.
        java.util.Set<String> keys = new java.util.LinkedHashSet<>();
        mediaRepository.findByCollectibleId(id).stream()
                .map(MediaAsset::getStorageKey)
                .filter(java.util.Objects::nonNull)
                .forEach(keys::add);
        // A main image stored on its own (not one of the photos) is ours to delete too.
        storage.keyOf(item.getPrimaryImageUrl()).ifPresent(keys::add);
        collectibleRepository.deleteById(id);
        if (!keys.isEmpty()) {
            AfterTransaction.onCommit(() -> {
                try {
                    storage.delete(keys);
                } catch (RuntimeException ex) {
                    log.warn("Photos of deleted piece {} left in storage: {}", id, ex.getClass().getSimpleName());
                }
            });
        }
    }
}
