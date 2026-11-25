package pe.collectioneer.recognition.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.recognition.application.dto.RecognitionFeedbackRequest;
import pe.collectioneer.recognition.domain.model.FeedbackVerdict;
import pe.collectioneer.recognition.domain.model.RecognitionFeedback;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/** Stores a user's answer about one of their own analyses. Last answer wins. */
@Service
public class SubmitRecognitionFeedbackUseCase {

    private final RecognitionAnalysisRepositoryPort analyses;
    private final CollectibleRepositoryPort collectibles;
    private final Clock clock;

    public SubmitRecognitionFeedbackUseCase(RecognitionAnalysisRepositoryPort analyses, CollectibleRepositoryPort collectibles) {
        this.analyses = analyses;
        this.collectibles = collectibles;
        this.clock = Clock.systemUTC();
    }

    @Transactional
    public void execute(Long userId, String analysisId, RecognitionFeedbackRequest request) {
        UUID id = parse(analysisId);
        // Someone else's analysis answers exactly like a missing one, so ids cannot be probed.
        analyses.findById(id)
                .filter(analysis -> analysis.belongsTo(userId))
                .orElseThrow(() -> new EntityNotFoundException("Análisis", analysisId));

        FeedbackVerdict verdict = FeedbackVerdict.fromWire(request.verdict()).orElseThrow(() ->
                new BusinessRuleValidationException(
                        "verdict debe ser correct, chose_match o incorrect.", "INVALID_FEEDBACK_VERDICT"));
        if (request.collectibleId() != null && collectibles.findById(request.collectibleId()).isEmpty()) {
            throw new BusinessRuleValidationException(
                    "La pieza indicada no existe en el catálogo.", "FEEDBACK_COLLECTIBLE_NOT_FOUND");
        }

        analyses.saveFeedback(new RecognitionFeedback(
                id,
                verdict,
                request.collectibleId(),
                request.correctedName(),
                request.correctedCategory(),
                Boolean.TRUE.equals(request.implicit()),
                Instant.now(clock)));
    }

    private static UUID parse(String analysisId) {
        try {
            return UUID.fromString(analysisId);
        } catch (IllegalArgumentException ex) {
            throw new EntityNotFoundException("Análisis", analysisId);
        }
    }
}
