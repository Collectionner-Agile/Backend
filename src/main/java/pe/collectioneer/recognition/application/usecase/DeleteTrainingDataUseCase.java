package pe.collectioneer.recognition.application.usecase;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import pe.collectioneer.recognition.domain.model.TrainingDataDeletion;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.recognition.domain.repository.TrainingImageStore;
import pe.collectioneer.shared.domain.UserAccountDeletionRequested;

/**
 * Withdrawing training consent: the user's kept photos and answers are deleted and their analyses
 * stop counting as consented. Objects go first, rows second: if the storage refuses, nothing is
 * forgotten and the user can simply retry.
 */
@Service
public class DeleteTrainingDataUseCase {

    private final RecognitionAnalysisRepositoryPort analyses;
    private final TrainingImageStore imageStore;

    public DeleteTrainingDataUseCase(RecognitionAnalysisRepositoryPort analyses, TrainingImageStore imageStore) {
        this.analyses = analyses;
        this.imageStore = imageStore;
    }

    public TrainingDataDeletion execute(Long userId) {
        imageStore.deleteAll(analyses.findTrainingImageKeysByUser(userId));
        return analyses.deleteTrainingDataByUser(userId);
    }

    /**
     * A deleted account keeps no scanner data: first the objects in storage, whose keys are in the
     * rows, then the rows. Runs inside the deletion transaction, so a storage failure aborts it.
     */
    @EventListener
    public void onAccountDeletion(UserAccountDeletionRequested event) {
        execute(event.userId());
        analyses.deleteAllByUser(event.userId());
    }
}
