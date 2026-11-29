package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface SpringDataRecognitionAnalysisRepository extends JpaRepository<RecognitionAnalysisJpaEntity, UUID> {

    Slice<RecognitionAnalysisJpaEntity> findByUserIdOrderByAnalyzedAtDescIdAsc(Long userId, Pageable page);

    // Keep the CASE in step with LabelSuggester.priority().
    @Query("""
            SELECT a FROM RecognitionAnalysisJpaEntity a
            LEFT JOIN RecognitionFeedbackJpaEntity f ON f.analysisId = a.id
            WHERE EXISTS (SELECT i.analysisId FROM RecognitionTrainingImageJpaEntity i WHERE i.analysisId = a.id)
              AND NOT EXISTS (SELECT r.analysisId FROM RecognitionReviewJpaEntity r WHERE r.analysisId = a.id)
            ORDER BY CASE
                       WHEN f.verdict = 'incorrect' THEN 0
                       WHEN f.analysisId IS NULL AND a.publishedCollectibleId IS NOT NULL THEN 1
                       WHEN a.confidence IS NULL OR a.confidence < 0.6 THEN 2
                       ELSE 3
                     END,
                     a.analyzedAt ASC, a.id ASC
            """)
    Slice<RecognitionAnalysisJpaEntity> findPendingReview(Pageable page);

    @Query("""
            SELECT a FROM RecognitionAnalysisJpaEntity a, RecognitionReviewJpaEntity r
            WHERE r.analysisId = a.id
            ORDER BY r.reviewedAt DESC, a.id ASC
            """)
    Slice<RecognitionAnalysisJpaEntity> findReviewed(Pageable page);

    @Modifying
    @Query("DELETE FROM RecognitionAnalysisJpaEntity a WHERE a.userId = :userId")
    int deleteByUser(@Param("userId") Long userId);

    @Modifying
    @Query("DELETE FROM RecognitionUsageJpaEntity u WHERE u.userId = :userId")
    int deleteUsageByUser(@Param("userId") Long userId);

    @Modifying
    @Query("DELETE FROM RecognitionIdempotencyJpaEntity e WHERE e.userId = :userId")
    int deleteCachedAnswersByUser(@Param("userId") Long userId);

    @Modifying
    @Query("UPDATE RecognitionAnalysisJpaEntity a SET a.trainingConsent = false WHERE a.userId = :userId AND a.trainingConsent = true")
    int withdrawConsent(@Param("userId") Long userId);
}
