package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.recognition.domain.model.AnalysisPage;
import pe.collectioneer.recognition.domain.model.FeedbackVerdict;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionFeedback;
import pe.collectioneer.recognition.domain.model.TrainingDataDeletion;
import pe.collectioneer.recognition.domain.model.TrainingImage;
import pe.collectioneer.recognition.domain.model.TrainingImageRef;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
public class RecognitionAnalysisRepositoryAdapter implements RecognitionAnalysisRepositoryPort {

    private final SpringDataRecognitionAnalysisRepository analyses;
    private final SpringDataRecognitionTrainingImageRepository images;
    private final SpringDataRecognitionFeedbackRepository feedback;
    private final SpringDataRecognitionReviewRepository reviews;
    private final Clock clock = Clock.systemUTC();

    public RecognitionAnalysisRepositoryAdapter(
            SpringDataRecognitionAnalysisRepository analyses,
            SpringDataRecognitionTrainingImageRepository images,
            SpringDataRecognitionFeedbackRepository feedback,
            SpringDataRecognitionReviewRepository reviews) {
        this.analyses = analyses;
        this.images = images;
        this.feedback = feedback;
        this.reviews = reviews;
    }

    @Override
    public void save(RecognitionAnalysis a) {
        analyses.save(new RecognitionAnalysisJpaEntity(
                a.id(), a.userId(), a.detected(), a.productName(), a.category(), a.catalogCategory(), a.brand(),
                a.model(), a.confidence(), a.matchedCollectibleId(), a.purchaseStatus(), a.modelVersion(),
                a.trainingConsent(), a.publishedCollectibleId(), a.analyzedAt(), a.categorySlug(),
                a.telemetry().promptVersion(), a.telemetry().latencyMs(), a.telemetry().inputTokens(),
                a.telemetry().outputTokens(), a.telemetry().visualModel()));
    }

    @Override
    public void saveTrainingImage(TrainingImage image) {
        images.save(new RecognitionTrainingImageJpaEntity(
                image.analysisId(), image.mimeType(), image.content(), image.storageKey(), Instant.now(clock)));
    }

    @Override
    public Optional<RecognitionAnalysis> findById(UUID id) {
        return analyses.findById(id).map(RecognitionAnalysisRepositoryAdapter::toDomain);
    }

    @Override
    public Optional<TrainingImage> findTrainingImage(UUID analysisId) {
        return images.findById(analysisId).map(RecognitionAnalysisRepositoryAdapter::toDomain);
    }

    @Override
    public void saveFeedback(RecognitionFeedback f) {
        // Primary key is the analysis id, so save() replaces an earlier answer.
        feedback.save(new RecognitionFeedbackJpaEntity(
                f.analysisId(), f.verdict().wire(), f.collectibleId(), f.correctedName(), f.correctedCategory(),
                f.implicit(), f.submittedAt(), f.correctedCategorySlug()));
    }

    @Override
    public Optional<RecognitionFeedback> findFeedback(UUID analysisId) {
        return feedback.findById(analysisId).map(RecognitionAnalysisRepositoryAdapter::toDomain);
    }

    @Override
    public void linkPublishedCollectible(UUID analysisId, Long collectibleId) {
        analyses.findById(analysisId).ifPresent(entity -> {
            entity.setPublishedCollectibleId(collectibleId);
            analyses.save(entity);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public AnalysisPage findByUser(Long userId, int page, int size) {
        var slice = analyses.findByUserIdOrderByAnalyzedAtDescIdAsc(userId, PageRequest.of(page, size));
        return new AnalysisPage(
                slice.getContent().stream().map(RecognitionAnalysisRepositoryAdapter::toDomain).toList(),
                slice.hasNext());
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, RecognitionFeedback> findFeedback(Collection<UUID> analysisIds) {
        if (analysisIds.isEmpty()) return Map.of();
        return feedback.findAllById(analysisIds).stream()
                .map(RecognitionAnalysisRepositoryAdapter::toDomain)
                .collect(Collectors.toMap(RecognitionFeedback::analysisId, f -> f));
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> findWithTrainingImage(Collection<UUID> analysisIds) {
        if (analysisIds.isEmpty()) return Set.of();
        return new HashSet<>(images.findExistingIds(analysisIds));
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findTrainingImageKeysByUser(Long userId) {
        return images.findStorageKeysByUser(userId);
    }

    @Override
    @Transactional
    public TrainingDataDeletion deleteTrainingDataByUser(Long userId) {
        int photos = images.deleteByUser(userId);
        int answers = feedback.deleteByUser(userId);
        // Curators' labels of those photos describe data that no longer exists.
        reviews.deleteByUser(userId);
        analyses.withdrawConsent(userId);
        return new TrainingDataDeletion(photos, answers);
    }

    @Override
    @Transactional
    public void deleteAllByUser(Long userId) {
        analyses.deleteByUser(userId);
        analyses.deleteUsageByUser(userId);
        analyses.deleteCachedAnswersByUser(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TrainingImageRef> findTrainingImagesCreatedBefore(Instant cutoff, int limit) {
        return images.findCreatedBefore(cutoff, PageRequest.of(0, limit)).stream()
                .map(ref -> new TrainingImageRef(ref.getAnalysisId(), ref.getStorageKey()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TrainingImage> findInlineTrainingImages(int limit) {
        return images.findInline(PageRequest.of(0, limit)).stream()
                .map(RecognitionAnalysisRepositoryAdapter::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public void moveTrainingImageToStorage(UUID analysisId, String storageKey) {
        images.findById(analysisId).ifPresent(entity -> {
            entity.moveToStorage(storageKey);
            images.save(entity);
        });
    }

    @Override
    @Transactional
    public void deleteTrainingImages(Collection<UUID> analysisIds) {
        if (!analysisIds.isEmpty()) images.deleteByIds(analysisIds);
    }

    private static RecognitionAnalysis toDomain(RecognitionAnalysisJpaEntity e) {
        return new RecognitionAnalysis(
                e.getId(), e.getUserId(), e.isDetected(), e.getProductName(), e.getCategory(),
                e.getCatalogCategory(), e.getBrand(), e.getModel(), e.getConfidence(),
                e.getMatchedCollectibleId(), e.getPurchaseStatus(), e.getModelVersion(),
                e.isTrainingConsent(), e.getPublishedCollectibleId(), e.getAnalyzedAt(), e.getCategorySlug(),
                new RecognitionAnalysis.Telemetry(e.getPromptVersion(), e.getLatencyMs(), e.getInputTokens(), e.getOutputTokens(),
                        e.getVisualModel()));
    }

    private static TrainingImage toDomain(RecognitionTrainingImageJpaEntity e) {
        return new TrainingImage(e.getAnalysisId(), e.getMimeType(), e.getContent(), e.getStorageKey());
    }

    private static RecognitionFeedback toDomain(RecognitionFeedbackJpaEntity e) {
        return new RecognitionFeedback(
                e.getAnalysisId(),
                FeedbackVerdict.fromWire(e.getVerdict()).orElseThrow(),
                e.getCollectibleId(), e.getCorrectedName(), e.getCorrectedCategory(), e.isImplicit(),
                e.getSubmittedAt(), e.getCorrectedCategorySlug());
    }
}
