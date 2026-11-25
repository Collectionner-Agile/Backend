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

    @Modifying
    @Query("UPDATE RecognitionAnalysisJpaEntity a SET a.trainingConsent = false WHERE a.userId = :userId AND a.trainingConsent = true")
    int withdrawConsent(@Param("userId") Long userId);
}
