package pe.collectioneer.recognition.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.recognition.domain.model.MetricsRow;
import pe.collectioneer.recognition.domain.repository.RecognitionMetricsPort;

import java.time.Instant;
import java.util.List;

@Component
public class RecognitionMetricsAdapter implements RecognitionMetricsPort {

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    public List<MetricsRow> findRows(Instant from, Instant to, int limit) {
        return entityManager.createQuery("""
                        SELECT new pe.collectioneer.recognition.domain.model.MetricsRow(
                            a.analyzedAt, a.categorySlug, a.purchaseStatus, a.confidence, a.latencyMs,
                            a.inputTokens, a.outputTokens, a.modelVersion, a.promptVersion,
                            a.trainingConsent, a.detected, f.verdict, r.decision, a.visualModel)
                        FROM RecognitionAnalysisJpaEntity a
                        LEFT JOIN RecognitionFeedbackJpaEntity f ON f.analysisId = a.id
                        LEFT JOIN RecognitionReviewJpaEntity r ON r.analysisId = a.id
                        WHERE a.analyzedAt >= :from AND a.analyzedAt < :to
                        ORDER BY a.analyzedAt ASC
                        """, MetricsRow.class)
                .setParameter("from", from)
                .setParameter("to", to)
                .setMaxResults(limit)
                .getResultList();
    }
}
