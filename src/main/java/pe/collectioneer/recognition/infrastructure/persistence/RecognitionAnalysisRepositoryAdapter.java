package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.stereotype.Component;
import pe.collectioneer.recognition.domain.model.FeedbackVerdict;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionFeedback;
import pe.collectioneer.recognition.domain.model.TrainingImage;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Component
public class RecognitionAnalysisRepositoryAdapter implements RecognitionAnalysisRepositoryPort {

    private final SpringDataRecognitionAnalysisRepository analyses;
    private final SpringDataRecognitionTrainingImageRepository images;
    private final SpringDataRecognitionFeedbackRepository feedback;
    private final Clock clock = Clock.systemUTC();

    public RecognitionAnalysisRepositoryAdapter(
            SpringDataRecognitionAnalysisRepository analyses,
            SpringDataRecognitionTrainingImageRepository images,
            SpringDataRecognitionFeedbackRepository feedback) {
        this.analyses = analyses;
        this.images = images;
        this.feedback = feedback;
    }

    @Override
    public void save(RecognitionAnalysis a) {
        analyses.save(new RecognitionAnalysisJpaEntity(
                a.id(), a.userId(), a.detected(), a.productName(), a.category(), a.catalogCategory(), a.brand(),
                a.model(), a.confidence(), a.matchedCollectibleId(), a.purchaseStatus(), a.modelVersion(),
                a.trainingConsent(), a.publishedCollectibleId(), a.analyzedAt()));
    }

    @Override
    public void saveTrainingImage(TrainingImage image) {
        images.save(new RecognitionTrainingImageJpaEntity(
                image.analysisId(), image.mimeType(), image.content(), Instant.now(clock)));
    }

    @Override
    public Optional<RecognitionAnalysis> findById(UUID id) {
        return analyses.findById(id).map(e -> new RecognitionAnalysis(
                e.getId(), e.getUserId(), e.isDetected(), e.getProductName(), e.getCategory(),
                e.getCatalogCategory(), e.getBrand(), e.getModel(), e.getConfidence(),
                e.getMatchedCollectibleId(), e.getPurchaseStatus(), e.getModelVersion(),
                e.isTrainingConsent(), e.getPublishedCollectibleId(), e.getAnalyzedAt()));
    }

    @Override
    public Optional<TrainingImage> findTrainingImage(UUID analysisId) {
        return images.findById(analysisId).map(e -> new TrainingImage(e.getAnalysisId(), e.getMimeType(), e.getContent()));
    }

    @Override
    public void saveFeedback(RecognitionFeedback f) {
        // Primary key is the analysis id, so save() replaces an earlier answer.
        feedback.save(new RecognitionFeedbackJpaEntity(
                f.analysisId(), f.verdict().wire(), f.collectibleId(), f.correctedName(), f.correctedCategory(),
                f.implicit(), f.submittedAt()));
    }

    @Override
    public Optional<RecognitionFeedback> findFeedback(UUID analysisId) {
        return feedback.findById(analysisId).map(e -> new RecognitionFeedback(
                e.getAnalysisId(),
                FeedbackVerdict.fromWire(e.getVerdict()).orElseThrow(),
                e.getCollectibleId(), e.getCorrectedName(), e.getCorrectedCategory(), e.isImplicit(),
                e.getSubmittedAt()));
    }

    @Override
    public void linkPublishedCollectible(UUID analysisId, Long collectibleId) {
        analyses.findById(analysisId).ifPresent(entity -> {
            entity.setPublishedCollectibleId(collectibleId);
            analyses.save(entity);
        });
    }
}
