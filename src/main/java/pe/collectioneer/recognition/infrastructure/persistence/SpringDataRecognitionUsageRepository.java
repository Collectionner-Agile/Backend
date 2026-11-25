package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;

@Repository
public interface SpringDataRecognitionUsageRepository extends JpaRepository<RecognitionUsageJpaEntity, Long> {

    long countByUserIdAndUsedAtAfter(Long userId, Instant since);

    @Query("SELECT MIN(u.usedAt) FROM RecognitionUsageJpaEntity u WHERE u.userId = :userId AND u.usedAt > :since")
    Instant findOldestAfter(@Param("userId") Long userId, @Param("since") Instant since);

    @Modifying
    @Query("DELETE FROM RecognitionUsageJpaEntity u WHERE u.usedAt <= :cutoff")
    int deleteUpTo(@Param("cutoff") Instant cutoff);
}
