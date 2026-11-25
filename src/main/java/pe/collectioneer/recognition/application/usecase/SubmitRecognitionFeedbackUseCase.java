package pe.collectioneer.recognition.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.domain.model.Category;
import pe.collectioneer.catalog.domain.repository.CategoryRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.catalog.domain.service.CategoryResolver;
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
    private final CategoryRepositoryPort categories;
    private final Clock clock;

    public SubmitRecognitionFeedbackUseCase(
            RecognitionAnalysisRepositoryPort analyses,
            CollectibleRepositoryPort collectibles,
            CategoryRepositoryPort categories) {
        this.analyses = analyses;
        this.collectibles = collectibles;
        this.categories = categories;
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
                Instant.now(clock),
                correctedSlug(request)));
    }

    /** The slug the user picked, or the taxonomy entry their free text names; null when neither. */
    private String correctedSlug(RecognitionFeedbackRequest request) {
        if (request.correctedCategorySlug() == null && request.correctedCategory() == null) return null;
        CategoryResolver resolver = categories.resolver();
        if (request.correctedCategorySlug() != null && !request.correctedCategorySlug().isBlank()) {
            return resolver.bySlug(request.correctedCategorySlug().trim())
                    .map(Category::slug)
                    .orElseThrow(() -> new BusinessRuleValidationException(
                            "La categoría indicada no existe.", "FEEDBACK_CATEGORY_NOT_FOUND"));
        }
        return resolver.resolve(request.correctedCategory()).map(Category::slug).orElse(null);
    }

    private static UUID parse(String analysisId) {
        try {
            return UUID.fromString(analysisId);
        } catch (IllegalArgumentException ex) {
            throw new EntityNotFoundException("Análisis", analysisId);
        }
    }
}
