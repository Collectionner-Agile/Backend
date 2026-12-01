package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.recognition.domain.model.ConditionAssessment;
import pe.collectioneer.recognition.domain.repository.ConditionAssessmentRepositoryPort;
import pe.collectioneer.shared.domain.ConditionGrade;
import pe.collectioneer.shared.domain.PriceEstimate;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Component
public class ConditionAssessmentRepositoryAdapter implements ConditionAssessmentRepositoryPort {

    private final SpringDataConditionAssessmentRepository repo;

    public ConditionAssessmentRepositoryAdapter(SpringDataConditionAssessmentRepository repo) {
        this.repo = repo;
    }

    @Override
    public void save(ConditionAssessment a) {
        repo.save(new ConditionAssessmentJpaEntity(a.id(), a.userId(), a.grade().score(), a.observations(),
                a.modelVersion(), a.assessedAt(), a.usedAt(),
                a.price() == null ? null : a.price().min(), a.price() == null ? null : a.price().max()));
    }

    @Override
    public Optional<ConditionAssessment> findById(UUID id) {
        return repo.findById(id).map(e -> new ConditionAssessment(e.getId(), e.getUserId(),
                ConditionGrade.of(e.getScore()), e.getObservations(), e.getModelVersion(), e.getAssessedAt(),
                e.getUsedAt(), PriceEstimate.stored(e.getPriceMin(), e.getPriceMax())));
    }

    @Override
    @Transactional
    public boolean markUsed(UUID id, Long userId, Long collectibleId, Instant now) {
        return repo.markUsed(id, userId, collectibleId, now) == 1;
    }

    @Override
    @Transactional
    public void deleteAllByUser(Long userId) {
        repo.deleteAllByUser(userId);
    }
}
