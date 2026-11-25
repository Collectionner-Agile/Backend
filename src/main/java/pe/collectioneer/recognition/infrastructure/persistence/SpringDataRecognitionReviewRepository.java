package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface SpringDataRecognitionReviewRepository extends JpaRepository<RecognitionReviewJpaEntity, UUID> {

    @Modifying
    @Query("""
            DELETE FROM RecognitionReviewJpaEntity r
            WHERE r.analysisId IN (SELECT a.id FROM RecognitionAnalysisJpaEntity a WHERE a.userId = :userId)
            """)
    int deleteByUser(@Param("userId") Long userId);
}
