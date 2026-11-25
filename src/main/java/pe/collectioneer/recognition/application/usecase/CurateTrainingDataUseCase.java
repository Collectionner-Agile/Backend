package pe.collectioneer.recognition.application.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import pe.collectioneer.catalog.domain.repository.CategoryRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.recognition.application.dto.ReviewQueueResponse;
import pe.collectioneer.recognition.application.dto.ReviewRequest;
import pe.collectioneer.recognition.domain.model.AnalysisPage;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionFeedback;
import pe.collectioneer.recognition.domain.model.RecognitionReview;
import pe.collectioneer.recognition.domain.model.ReviewDecision;
import pe.collectioneer.recognition.domain.model.TrainingImage;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.recognition.domain.repository.RecognitionReviewPort;
import pe.collectioneer.recognition.domain.repository.TrainingImageStore;
import pe.collectioneer.recognition.domain.service.LabelSuggester;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Curation of consented training photos (plan phase 2.4). Admins only; the controller enforces
 * the role. Every photo view is logged with the reviewer and the analysis id.
 */
@Service
public class CurateTrainingDataUseCase {

    public static final int MAX_PAGE_SIZE = 50;
    private static final Logger log = LoggerFactory.getLogger(CurateTrainingDataUseCase.class);

    private final RecognitionReviewPort reviews;
    private final RecognitionAnalysisRepositoryPort analyses;
    private final CollectibleRepositoryPort collectibles;
    private final CategoryRepositoryPort categories;
    private final TrainingImageStore imageStore;
    private final Clock clock = Clock.systemUTC();

    public CurateTrainingDataUseCase(
            RecognitionReviewPort reviews,
            RecognitionAnalysisRepositoryPort analyses,
            CollectibleRepositoryPort collectibles,
            CategoryRepositoryPort categories,
            TrainingImageStore imageStore) {
        this.reviews = reviews;
        this.analyses = analyses;
        this.collectibles = collectibles;
        this.categories = categories;
        this.imageStore = imageStore;
    }

    public record Photo(byte[] content, String mimeType) {
    }

    public ReviewQueueResponse queue(String status, int page, int size) {
        if (page < 0 || page > 10_000 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessRuleValidationException(
                    "page debe ser >= 0 y size entre 1 y " + MAX_PAGE_SIZE + ".", "INVALID_PAGE");
        }
        boolean pending = switch (status) {
            case "pending" -> true;
            case "reviewed" -> false;
            default -> throw new BusinessRuleValidationException("status debe ser pending o reviewed.", "INVALID_REVIEW_STATUS");
        };
        AnalysisPage result = pending ? reviews.findPending(page, size) : reviews.findReviewed(page, size);
        List<UUID> ids = result.items().stream().map(RecognitionAnalysis::id).toList();
        Map<UUID, RecognitionFeedback> feedback = analyses.findFeedback(ids);
        Map<UUID, RecognitionReview> done = reviews.findAll(ids);
        List<Long> pieces = result.items().stream()
                .flatMap(a -> Stream.of(
                        a.matchedCollectibleId(),
                        a.publishedCollectibleId(),
                        feedback.get(a.id()) == null ? null : feedback.get(a.id()).collectibleId()))
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, String> pieceSlugs = collectibles.findCategorySlugs(pieces);

        List<ReviewQueueResponse.Item> items = result.items().stream()
                .map(a -> {
                    RecognitionFeedback f = feedback.get(a.id());
                    return ReviewQueueResponse.Item.from(a, f, done.get(a.id()),
                            LabelSuggester.suggest(a, f, pieceSlugs), LabelSuggester.priority(a, f));
                })
                .toList();
        return new ReviewQueueResponse(status, items, page, size, result.hasMore());
    }

    public ReviewQueueResponse.Review review(Long reviewerId, String analysisId, ReviewRequest request) {
        UUID id = parse(analysisId);
        requirePhoto(id);
        ReviewDecision decision = ReviewDecision.fromWire(request.decision()).orElseThrow(() ->
                new BusinessRuleValidationException("decision debe ser accepted, corrected o discarded.", "INVALID_REVIEW_DECISION"));
        String label = request.labelSlug() == null || request.labelSlug().isBlank() ? null : request.labelSlug().trim();
        if (label != null && categories.resolver().bySlug(label).isEmpty()) {
            throw new BusinessRuleValidationException("La categoría indicada no existe.", "REVIEW_CATEGORY_NOT_FOUND");
        }
        RecognitionReview review = new RecognitionReview(id, decision, label, reviewerId, request.note(), Instant.now(clock));
        reviews.save(review);
        log.info("Training photo {} reviewed by user {}: {}", id, reviewerId, decision.wire());
        return ReviewQueueResponse.Review.from(review);
    }

    public Photo photo(Long reviewerId, String analysisId) {
        UUID id = parse(analysisId);
        TrainingImage image = requirePhoto(id);
        byte[] content = image.inline()
                ? image.content()
                : imageStore.load(image.storageKey()).orElseThrow(() -> new EntityNotFoundException("Foto de entrenamiento", analysisId));
        // Who looked at which photo: the privacy notice promises that only curators see them.
        log.info("Training photo {} viewed by user {}", id, reviewerId);
        return new Photo(content, image.mimeType());
    }

    private TrainingImage requirePhoto(UUID id) {
        return analyses.findTrainingImage(id)
                .orElseThrow(() -> new EntityNotFoundException("Foto de entrenamiento", id.toString()));
    }

    private static UUID parse(String analysisId) {
        try {
            return UUID.fromString(analysisId);
        } catch (IllegalArgumentException ex) {
            throw new EntityNotFoundException("Análisis", analysisId);
        }
    }
}
