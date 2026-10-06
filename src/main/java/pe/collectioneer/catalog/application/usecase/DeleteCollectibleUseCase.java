package pe.collectioneer.catalog.application.usecase;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class DeleteCollectibleUseCase {

    private final CollectibleRepositoryPort collectibleRepository;

    public DeleteCollectibleUseCase(CollectibleRepositoryPort collectibleRepository) {
        this.collectibleRepository = collectibleRepository;
    }

    @Transactional
    public void execute(Long id) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        CollectibleItem item = collectibleRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Pieza de colección no encontrada con ID: " + id));

        // Ownership check - prevent IDOR
        if (!item.getOwnerId().equals(currentUserId)) {
            throw new AccessDeniedException("No tienes permisos para eliminar este coleccionable.");
        }

        // Business rule: Cannot delete if linked to active auction
        if (item.isLinkedToProcess() || item.getActiveAuctionId() != null) {
            throw new BusinessRuleValidationException(
                    "No se puede eliminar una pieza vinculada a una subasta o proceso activo.",
                    "CANNOT_DELETE_ACTIVE_AUCTION_COLLECTIBLE"
            );
        }

        collectibleRepository.deleteById(id);
    }
}
