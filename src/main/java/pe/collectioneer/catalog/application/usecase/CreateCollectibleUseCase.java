package pe.collectioneer.catalog.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.application.dto.CollectibleResponse;
import pe.collectioneer.catalog.application.dto.CreateCollectibleRequest;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.util.UUID;

@Service
public class CreateCollectibleUseCase {

    private final CollectibleRepositoryPort collectibleRepository;
    private final UserRepositoryPort userRepository;
    private final RecognitionAnalysisRepositoryPort recognitionAnalyses;

    public CreateCollectibleUseCase(
            CollectibleRepositoryPort collectibleRepository,
            UserRepositoryPort userRepository,
            RecognitionAnalysisRepositoryPort recognitionAnalyses) {
        this.collectibleRepository = collectibleRepository;
        this.userRepository = userRepository;
        this.recognitionAnalyses = recognitionAnalyses;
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
        linkRecognition(request.recognitionAnalysisId(), currentUserId, savedItem.getId());

        String ownerName = userRepository.findById(currentUserId)
                .map(u -> u.getUsername())
                .orElse("collector_" + currentUserId);

        return CollectibleResponse.fromDomain(savedItem, ownerName);
    }

    /**
     * The published piece is the author's label for the scan that proposed it. Publishing is what
     * the user came to do, so an unknown, foreign or already-used analysis id is ignored rather
     * than rejected.
     */
    private void linkRecognition(String analysisId, Long userId, Long collectibleId) {
        if (analysisId == null || analysisId.isBlank()) return;
        UUID id;
        try {
            id = UUID.fromString(analysisId.trim());
        } catch (IllegalArgumentException ex) {
            return;
        }
        recognitionAnalyses.findById(id)
                .filter(analysis -> analysis.belongsTo(userId) && analysis.publishedCollectibleId() == null)
                .ifPresent(analysis -> recognitionAnalyses.linkPublishedCollectible(id, collectibleId));
    }
}
