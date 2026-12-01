package pe.collectioneer.recognition.application.usecase;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pe.collectioneer.recognition.domain.repository.ConditionAssessmentRepositoryPort;
import pe.collectioneer.shared.domain.UserAccountDeletionRequested;

/**
 * A deleted account's assessments go with it; its published pieces keep their own copy of the
 * score. Runs inside the deletion transaction.
 */
@Component
class ConditionAssessmentCleanup {

    private final ConditionAssessmentRepositoryPort assessments;

    ConditionAssessmentCleanup(ConditionAssessmentRepositoryPort assessments) {
        this.assessments = assessments;
    }

    @EventListener
    void on(UserAccountDeletionRequested event) {
        assessments.deleteAllByUser(event.userId());
    }
}
