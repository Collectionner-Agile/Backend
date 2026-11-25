package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.recognition.domain.model.AnalysisPage;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionReview;
import pe.collectioneer.recognition.domain.model.ReviewDecision;
import pe.collectioneer.recognition.domain.repository.RecognitionReviewPort;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class RecognitionReviewAdapter implements RecognitionReviewPort {

    private final SpringDataRecognitionAnalysisRepository analyses;
    private final SpringDataRecognitionReviewRepository reviews;

    public RecognitionReviewAdapter(SpringDataRecognitionAnalysisRepository analyses, SpringDataRecognitionReviewRepository reviews) {
        this.analyses = analyses;
        this.reviews = reviews;
    }

    @Override
    @Transactional(readOnly = true)
    public AnalysisPage findPending(int page, int size) {
        return toPage(analyses.findPendingReview(PageRequest.of(page, size)));
    }

    @Override
    @Transactional(readOnly = true)
    public AnalysisPage findReviewed(int page, int size) {
        return toPage(analyses.findReviewed(PageRequest.of(page, size)));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, RecognitionReview> findAll(Collection<UUID> analysisIds) {
        if (analysisIds.isEmpty()) return Map.of();
        return reviews.findAllById(analysisIds).stream()
                .map(RecognitionReviewAdapter::toDomain)
                .collect(Collectors.toMap(RecognitionReview::analysisId, r -> r));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RecognitionReview> find(UUID analysisId) {
        return reviews.findById(analysisId).map(RecognitionReviewAdapter::toDomain);
    }

    @Override
    @Transactional
    public void save(RecognitionReview review) {
        // Primary key is the analysis id, so save() replaces an earlier review.
        reviews.save(new RecognitionReviewJpaEntity(review.analysisId(), review.decision().wire(), review.labelSlug(),
                review.reviewerId(), review.note(), review.reviewedAt()));
    }

    private static AnalysisPage toPage(Slice<RecognitionAnalysisJpaEntity> slice) {
        return new AnalysisPage(slice.getContent().stream().map(RecognitionReviewAdapter::toDomain).toList(), slice.hasNext());
    }

    private static RecognitionAnalysis toDomain(RecognitionAnalysisJpaEntity e) {
        return new RecognitionAnalysis(
                e.getId(), e.getUserId(), e.isDetected(), e.getProductName(), e.getCategory(),
                e.getCatalogCategory(), e.getBrand(), e.getModel(), e.getConfidence(),
                e.getMatchedCollectibleId(), e.getPurchaseStatus(), e.getModelVersion(),
                e.isTrainingConsent(), e.getPublishedCollectibleId(), e.getAnalyzedAt(), e.getCategorySlug());
    }

    private static RecognitionReview toDomain(RecognitionReviewJpaEntity e) {
        return new RecognitionReview(e.getAnalysisId(), ReviewDecision.fromWire(e.getDecision()).orElseThrow(),
                e.getLabelSlug(), e.getReviewerId(), e.getNote(), e.getReviewedAt());
    }
}
