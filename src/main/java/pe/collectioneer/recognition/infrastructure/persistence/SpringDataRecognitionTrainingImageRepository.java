package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface SpringDataRecognitionTrainingImageRepository extends JpaRepository<RecognitionTrainingImageJpaEntity, UUID> {

    /** Rows of a photo without its bytes: [analysisId, storageKey]. */
    interface Ref {
        UUID getAnalysisId();
        String getStorageKey();
    }

    @Query("SELECT i.analysisId FROM RecognitionTrainingImageJpaEntity i WHERE i.analysisId IN :ids")
    List<UUID> findExistingIds(@Param("ids") Collection<UUID> ids);

    @Query("""
            SELECT i.storageKey FROM RecognitionTrainingImageJpaEntity i
            WHERE i.storageKey IS NOT NULL
              AND i.analysisId IN (SELECT a.id FROM RecognitionAnalysisJpaEntity a WHERE a.userId = :userId)
            """)
    List<String> findStorageKeysByUser(@Param("userId") Long userId);

    @Modifying
    @Query("""
            DELETE FROM RecognitionTrainingImageJpaEntity i
            WHERE i.analysisId IN (SELECT a.id FROM RecognitionAnalysisJpaEntity a WHERE a.userId = :userId)
            """)
    int deleteByUser(@Param("userId") Long userId);

    @Query("""
            SELECT i.analysisId AS analysisId, i.storageKey AS storageKey FROM RecognitionTrainingImageJpaEntity i
            WHERE i.createdAt < :cutoff ORDER BY i.createdAt
            """)
    List<Ref> findCreatedBefore(@Param("cutoff") Instant cutoff, Pageable page);

    @Query("SELECT i FROM RecognitionTrainingImageJpaEntity i WHERE i.content IS NOT NULL ORDER BY i.createdAt")
    List<RecognitionTrainingImageJpaEntity> findInline(Pageable page);

    @Modifying
    @Query("DELETE FROM RecognitionTrainingImageJpaEntity i WHERE i.analysisId IN :ids")
    int deleteByIds(@Param("ids") Collection<UUID> ids);
}
