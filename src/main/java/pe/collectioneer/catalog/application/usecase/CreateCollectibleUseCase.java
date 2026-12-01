package pe.collectioneer.catalog.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.application.dto.CollectibleResponse;
import pe.collectioneer.catalog.application.dto.CreateCollectibleRequest;
import pe.collectioneer.catalog.domain.model.AiCondition;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.recognition.domain.model.ConditionAssessment;
import pe.collectioneer.recognition.domain.repository.ConditionAssessmentRepositoryPort;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class CreateCollectibleUseCase {

    private final CollectibleRepositoryPort collectibleRepository;
    private final UserRepositoryPort userRepository;
    private final RecognitionAnalysisRepositoryPort recognitionAnalyses;
    private final ConditionAssessmentRepositoryPort conditionAssessments;

    public CreateCollectibleUseCase(
            CollectibleRepositoryPort collectibleRepository,
            UserRepositoryPort userRepository,
            RecognitionAnalysisRepositoryPort recognitionAnalyses,
            ConditionAssessmentRepositoryPort conditionAssessments) {
        this.collectibleRepository = collectibleRepository;
        this.userRepository = userRepository;
        this.recognitionAnalyses = recognitionAnalyses;
        this.conditionAssessments = conditionAssessments;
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

        Optional<ConditionAssessment> assessment = usableAssessment(request.conditionAssessmentId(), currentUserId);
        assessment.ifPresent(found -> newItem.attachAiCondition(new AiCondition(found.grade(), found.assessedAt(), found.price())));

        CollectibleItem savedItem = collectibleRepository.save(newItem);
        // Taken in this transaction: if another publication got it first, this piece is not created.
        assessment.ifPresent(found -> {
            if (!conditionAssessments.markUsed(found.id(), currentUserId, savedItem.getId(), Instant.now())) {
                throw invalidAssessment();
            }
        });
        linkRecognition(request.recognitionAnalysisId(), currentUserId, savedItem.getId());

        String ownerName = userRepository.findById(currentUserId)
                .map(u -> u.getUsername())
                .orElse("collector_" + currentUserId);

        return CollectibleResponse.fromDomain(savedItem, ownerName);
    }

    /**
     * The score is part of what the author chose to publish, so unlike the scan below, an
     * assessment that cannot be used is refused: unknown, someone else's or already used.
     */
    private Optional<ConditionAssessment> usableAssessment(String assessmentId, Long userId) {
        if (assessmentId == null || assessmentId.isBlank()) return Optional.empty();
        UUID id;
        try {
            id = UUID.fromString(assessmentId.trim());
        } catch (IllegalArgumentException ex) {
            throw invalidAssessment();
        }
        return Optional.of(conditionAssessments.findById(id)
                .filter(assessment -> assessment.isUsableBy(userId))
                .orElseThrow(CreateCollectibleUseCase::invalidAssessment));
    }

    private static BusinessRuleValidationException invalidAssessment() {
        return new BusinessRuleValidationException(
                "La valorización por IA no es válida o ya se usó. Vuelve a valorizar la pieza o publícala sin valorización.",
                "CONDITION_ASSESSMENT_INVALID");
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
