package pe.collectioneer.recognition.domain.repository;

import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionFeedback;
import pe.collectioneer.recognition.domain.model.TrainingImage;

import java.util.Optional;
import java.util.UUID;

public interface RecognitionAnalysisRepositoryPort {

    void save(RecognitionAnalysis analysis);

    void saveTrainingImage(TrainingImage image);

    Optional<RecognitionAnalysis> findById(UUID id);

    Optional<TrainingImage> findTrainingImage(UUID analysisId);

    /** Inserts or replaces the single feedback row of the analysis. */
    void saveFeedback(RecognitionFeedback feedback);

    Optional<RecognitionFeedback> findFeedback(UUID analysisId);

    void linkPublishedCollectible(UUID analysisId, Long collectibleId);
}
