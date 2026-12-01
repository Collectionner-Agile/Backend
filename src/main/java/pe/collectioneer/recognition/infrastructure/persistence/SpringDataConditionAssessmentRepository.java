package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface SpringDataConditionAssessmentRepository extends JpaRepository<ConditionAssessmentJpaEntity, UUID> {

    // The condition is in the UPDATE itself: two publications cannot both take one assessment.
    @Modifying
    @Query("UPDATE ConditionAssessmentJpaEntity a SET a.usedAt = :now, a.collectibleId = :collectibleId "
            + "WHERE a.id = :id AND a.userId = :userId AND a.usedAt IS NULL")
    int markUsed(@Param("id") UUID id, @Param("userId") Long userId, @Param("collectibleId") Long collectibleId,
                 @Param("now") Instant now);

    @Modifying
    @Query("DELETE FROM ConditionAssessmentJpaEntity a WHERE a.userId = :userId")
    void deleteAllByUser(@Param("userId") Long userId);
}
