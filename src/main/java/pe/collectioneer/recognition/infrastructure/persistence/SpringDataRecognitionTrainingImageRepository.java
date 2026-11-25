package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface SpringDataRecognitionTrainingImageRepository extends JpaRepository<RecognitionTrainingImageJpaEntity, UUID> {
}
