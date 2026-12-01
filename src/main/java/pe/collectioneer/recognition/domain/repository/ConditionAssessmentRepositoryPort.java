package pe.collectioneer.recognition.domain.repository;

import pe.collectioneer.recognition.domain.model.ConditionAssessment;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface ConditionAssessmentRepositoryPort {

    void save(ConditionAssessment assessment);

    Optional<ConditionAssessment> findById(UUID id);

    /**
     * Takes the author's assessment for a published piece, in the caller's transaction. False when it
     * is not theirs or already taken, including by a publication that committed a moment ago.
     */
    boolean markUsed(UUID id, Long userId, Long collectibleId, Instant now);

    void deleteAllByUser(Long userId);
}
