package pe.collectioneer.catalog.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.application.dto.CollectibleResponse;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class GetCollectiblesUseCase {

    private final CollectibleRepositoryPort collectibleRepository;
    private final UserRepositoryPort userRepository;

    public GetCollectiblesUseCase(
            CollectibleRepositoryPort collectibleRepository,
            UserRepositoryPort userRepository) {
        this.collectibleRepository = collectibleRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<CollectibleResponse> execute(String category) {
        List<CollectibleItem> items;
        if (category != null && !category.isBlank() && !"all".equalsIgnoreCase(category.trim())) {
            items = collectibleRepository.findByCategory(category.trim());
        } else {
            items = collectibleRepository.findAll();
        }

        // Cache user names to avoid N+1 queries
        Map<Long, String> ownerNames = items.stream()
                .map(CollectibleItem::getOwnerId)
                .distinct()
                .collect(Collectors.toMap(
                        id -> id,
                        id -> userRepository.findById(id).map(u -> u.getUsername()).orElse("collector_" + id)
                ));

        return items.stream()
                .map(item -> CollectibleResponse.fromDomain(item, ownerNames.get(item.getOwnerId())))
                .toList();
    }
}
