package pe.collectioneer.recognition.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import pe.collectioneer.recognition.domain.model.TrainingDataDeletion;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.recognition.domain.repository.TrainingImageStore;
import pe.collectioneer.shared.domain.ServiceUnavailableException;
import pe.collectioneer.shared.domain.UserAccountDeletionRequested;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeleteTrainingDataUseCaseTest {

    private final RecognitionAnalysisRepositoryPort analyses = mock(RecognitionAnalysisRepositoryPort.class);
    private final TrainingImageStore store = mock(TrainingImageStore.class);
    private final DeleteTrainingDataUseCase useCase = new DeleteTrainingDataUseCase(analyses, store);

    @Test
    @DisplayName("Objects are deleted before the rows that point to them")
    void objectsFirst() {
        when(analyses.findTrainingImageKeysByUser(7L)).thenReturn(List.of("a.jpg", "b.jpg"));
        when(analyses.deleteTrainingDataByUser(7L)).thenReturn(new TrainingDataDeletion(2, 1));

        assertThat(useCase.execute(7L)).isEqualTo(new TrainingDataDeletion(2, 1));

        InOrder order = inOrder(store, analyses);
        order.verify(store).deleteAll(List.of("a.jpg", "b.jpg"));
        order.verify(analyses).deleteTrainingDataByUser(7L);
    }

    @Test
    @DisplayName("If storage refuses, no row is deleted, so the user can retry")
    void storageFailureKeepsRows() {
        when(analyses.findTrainingImageKeysByUser(7L)).thenReturn(List.of("a.jpg"));
        doThrow(new ServiceUnavailableException("down", "TRAINING_STORAGE_UNAVAILABLE")).when(store).deleteAll(any());

        assertThatThrownBy(() -> useCase.execute(7L)).isInstanceOf(ServiceUnavailableException.class);
        verify(analyses, never()).deleteTrainingDataByUser(any());
    }

    @Test
    @DisplayName("Account deletion removes the user's objects, then every scanner row")
    void accountDeletion() {
        when(analyses.findTrainingImageKeysByUser(9L)).thenReturn(List.of("c.jpg"));

        useCase.onAccountDeletion(new UserAccountDeletionRequested(9L));

        // No cascade does this: the account row stays, anonymized.
        InOrder order = inOrder(store, analyses);
        order.verify(store).deleteAll(List.of("c.jpg"));
        order.verify(analyses).deleteTrainingDataByUser(9L);
        order.verify(analyses).deleteAllByUser(9L);
    }
}
