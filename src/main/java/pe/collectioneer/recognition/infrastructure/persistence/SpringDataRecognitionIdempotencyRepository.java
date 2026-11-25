package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;

@Repository
public interface SpringDataRecognitionIdempotencyRepository extends JpaRepository<RecognitionIdempotencyJpaEntity, String> {

    @Modifying
    @Query("DELETE FROM RecognitionIdempotencyJpaEntity e WHERE e.expiresAt <= :now")
    int deleteExpired(@Param("now") Instant now);
}
