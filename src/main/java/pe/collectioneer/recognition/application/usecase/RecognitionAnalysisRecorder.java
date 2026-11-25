package pe.collectioneer.recognition.application.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.TrainingImage;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;

/**
 * Keeps what an analysis concluded so feedback and listings can refer to it. The photo is kept
 * only with training consent. Runs in its own write transaction because the analysis itself is
 * read-only. Callers use {@link #recordQuietly}: a result is worth more than its record.
 */
@Service
public class RecognitionAnalysisRecorder {

    private static final Logger log = LoggerFactory.getLogger(RecognitionAnalysisRecorder.class);

    private final RecognitionAnalysisRepositoryPort repository;

    public RecognitionAnalysisRecorder(RecognitionAnalysisRepositoryPort repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(RecognitionAnalysis analysis, byte[] image, String mimeType) {
        repository.save(analysis);
        if (analysis.trainingConsent()) {
            repository.saveTrainingImage(new TrainingImage(analysis.id(), mimeType, image));
        }
    }

    /**
     * Calls {@link #record} through the given proxy so the whole transaction, commit included, is
     * inside the catch: database errors often surface only at commit.
     */
    public static void recordQuietly(RecognitionAnalysisRecorder proxy, RecognitionAnalysis analysis, byte[] image, String mimeType) {
        try {
            proxy.record(analysis, image, mimeType);
        } catch (RuntimeException ex) {
            // Identifiers only: never image bytes or user data.
            log.warn("Could not record recognition analysis {}: {}", analysis.id(), ex.getClass().getSimpleName());
        }
    }
}
