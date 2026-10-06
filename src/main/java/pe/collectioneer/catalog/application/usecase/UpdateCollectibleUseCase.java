package pe.collectioneer.catalog.application.usecase;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.application.dto.CollectibleResponse;
import pe.collectioneer.catalog.application.dto.UpdateCollectibleRequest;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class UpdateCollectibleUseCase {

    private final CollectibleRepositoryPort collectibleRepository;
    private final UserRepositoryPort userRepository;

    public UpdateCollectibleUseCase(
            CollectibleRepositoryPort collectibleRepository,
            UserRepositoryPort userRepository) {
        this.collectibleRepository = collectibleRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public CollectibleResponse execute(Long id, UpdateCollectibleRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        CollectibleItem item = collectibleRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Pieza de colección no encontrada con ID: " + id));

        // Ownership check - prevent IDOR
        if (!item.getOwnerId().equals(currentUserId)) {
            throw new AccessDeniedException("No tienes permisos para modificar este coleccionable.");
        }

        item.updateDetails(
                request.name(),
                request.description(),
                request.value(),
                request.category(),
                request.eraYear(),
                request.primaryImageUrl()
        );

        CollectibleItem updated = collectibleRepository.save(item);

        String ownerName = userRepository.findById(item.getOwnerId())
                .map(u -> u.getUsername())
                .orElse("collector_" + item.getOwnerId());

        return CollectibleResponse.fromDomain(updated, ownerName);
    }
}
