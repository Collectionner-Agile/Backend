package pe.collectioneer.recognition.application.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.TrainingImage;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.recognition.domain.repository.TrainingImageStore;

import java.util.List;
import java.util.Optional;

/**
 * Keeps what an analysis concluded so feedback and listings can refer to it. The photo is kept
 * only with training consent: in object storage when one is configured, otherwise in the row.
 * Callers use {@link #recordQuietly}: a result is worth more than its record.
 */
@Service
public class RecognitionAnalysisRecorder {

    private static final Logger log = LoggerFactory.getLogger(RecognitionAnalysisRecorder.class);

    private final RecognitionAnalysisRepositoryPort repository;
    private final TrainingImageStore imageStore;
    private final TransactionTemplate transactions;

    public RecognitionAnalysisRecorder(
            RecognitionAnalysisRepositoryPort repository,
            TrainingImageStore imageStore,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.imageStore = imageStore;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void record(RecognitionAnalysis analysis, byte[] image, String mimeType) {
        boolean keepPhoto = analysis.trainingConsent();
        Optional<String> storageKey = Optional.empty();
        if (keepPhoto) {
            // Upload before opening the transaction so no connection waits on the network.
            try {
                storageKey = imageStore.put(analysis.id(), mimeType, image);
            } catch (RuntimeException ex) {
                // The analysis is still worth recording (feedback, history); the photo is lost.
                log.warn("Training photo of analysis {} not stored: {}", analysis.id(), ex.getClass().getSimpleName());
                keepPhoto = false;
            }
        }
        boolean savePhoto = keepPhoto;
        String key = storageKey.orElse(null);
        try {
            transactions.executeWithoutResult(status -> {
                repository.save(analysis);
                if (savePhoto) {
                    repository.saveTrainingImage(key == null
                            ? new TrainingImage(analysis.id(), mimeType, image)
                            : TrainingImage.stored(analysis.id(), mimeType, key));
                }
            });
        } catch (RuntimeException ex) {
            // Without its row nobody could find the object again to delete it.
            if (key != null) deleteOrphan(key);
            throw ex;
        }
    }

    private void deleteOrphan(String key) {
        try {
            imageStore.deleteAll(List.of(key));
        } catch (RuntimeException ex) {
            log.error("Orphaned training photo {} could not be deleted: {}", key, ex.getClass().getSimpleName());
        }
    }

    /**
     * Calls {@link #record} so that the whole write, commit included, is inside the catch:
     * database errors often surface only at commit.
     */
    public static void recordQuietly(RecognitionAnalysisRecorder recorder, RecognitionAnalysis analysis, byte[] image, String mimeType) {
        try {
            recorder.record(analysis, image, mimeType);
        } catch (RuntimeException ex) {
            // Identifiers only: never image bytes or user data.
            log.warn("Could not record recognition analysis {}: {}", analysis.id(), ex.getClass().getSimpleName());
        }
    }
}
