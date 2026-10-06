package pe.collectioneer.catalog.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.application.dto.CollectibleResponse;
import pe.collectioneer.catalog.application.dto.CreateCollectibleRequest;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

@Service
public class CreateCollectibleUseCase {

    private final CollectibleRepositoryPort collectibleRepository;
    private final UserRepositoryPort userRepository;

    public CreateCollectibleUseCase(
            CollectibleRepositoryPort collectibleRepository,
            UserRepositoryPort userRepository) {
        this.collectibleRepository = collectibleRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public CollectibleResponse execute(CreateCollectibleRequest request) {
        // Enforce authenticated user ownership to prevent IDOR
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        CollectibleItem newItem = CollectibleItem.createNew(
                currentUserId,
                request.communityId() != null ? request.communityId() : 1L,
                request.name(),
                request.description(),
                request.value(),
                request.category(),
                request.eraYear(),
                request.primaryImageUrl()
        );

        CollectibleItem savedItem = collectibleRepository.save(newItem);

        String ownerName = userRepository.findById(currentUserId)
                .map(u -> u.getUsername())
                .orElse("collector_" + currentUserId);

        return CollectibleResponse.fromDomain(savedItem, ownerName);
    }
}
