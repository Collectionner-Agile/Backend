package pe.collectioneer.recognition.domain.repository;

import pe.collectioneer.recognition.domain.model.AnalysisPage;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionFeedback;
import pe.collectioneer.recognition.domain.model.TrainingDataDeletion;
import pe.collectioneer.recognition.domain.model.TrainingImage;
import pe.collectioneer.recognition.domain.model.TrainingImageRef;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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

    /** The user's analyses, newest first. */
    AnalysisPage findByUser(Long userId, int page, int size);

    Map<UUID, RecognitionFeedback> findFeedback(Collection<UUID> analysisIds);

    /** Which of these analyses still have a stored photo. */
    Set<UUID> findWithTrainingImage(Collection<UUID> analysisIds);

    /** Object-storage keys of every photo the user consented to keep. */
    List<String> findTrainingImageKeysByUser(Long userId);

    /** Deletes the user's photos and answers, and marks their analyses as without consent. */
    TrainingDataDeletion deleteTrainingDataByUser(Long userId);

    /**
     * Removes the user's analyses and the shared records of their scanner use (counted calls and
     * cached answers). Call after {@link #deleteTrainingDataByUser}.
     */
    void deleteAllByUser(Long userId);

    /** Photos stored before {@code cutoff}, oldest first, without their bytes. */
    List<TrainingImageRef> findTrainingImagesCreatedBefore(Instant cutoff, int limit);

    /** Photos whose bytes are still in the database row. */
    List<TrainingImage> findInlineTrainingImages(int limit);

    /** Replaces the inline bytes of a photo with its object-storage key. */
    void moveTrainingImageToStorage(UUID analysisId, String storageKey);

    void deleteTrainingImages(Collection<UUID> analysisIds);
}
