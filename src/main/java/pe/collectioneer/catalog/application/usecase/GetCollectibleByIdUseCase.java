package pe.collectioneer.catalog.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.application.dto.CollectibleResponse;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;

@Service
public class GetCollectibleByIdUseCase {

    private final CollectibleRepositoryPort collectibleRepository;
    private final UserRepositoryPort userRepository;

    public GetCollectibleByIdUseCase(
            CollectibleRepositoryPort collectibleRepository,
            UserRepositoryPort userRepository) {
        this.collectibleRepository = collectibleRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public CollectibleResponse execute(Long id) {
        CollectibleItem item = collectibleRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Coleccionable", id));

        String ownerName = userRepository.findById(item.getOwnerId())
                .map(u -> u.getUsername())
                .orElse("collector_" + item.getOwnerId());

        return CollectibleResponse.fromDomain(item, ownerName);
    }
}
