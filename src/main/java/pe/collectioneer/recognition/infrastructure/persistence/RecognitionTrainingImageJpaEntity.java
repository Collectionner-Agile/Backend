package pe.collectioneer.recognition.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "recognition_training_images")
public class RecognitionTrainingImageJpaEntity {

    @Id
    @Column(name = "analysis_id")
    private UUID analysisId;

    @Column(name = "mime_type", nullable = false, length = 40)
    private String mimeType;

    // BYTEA as in V7 (not an OID large object); H2 accepts it as an unbounded VARBINARY.
    @Column(nullable = false, columnDefinition = "bytea")
    private byte[] content;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected RecognitionTrainingImageJpaEntity() {
    }

    RecognitionTrainingImageJpaEntity(UUID analysisId, String mimeType, byte[] content, Instant createdAt) {
        this.analysisId = analysisId;
        this.mimeType = mimeType;
        this.content = content;
        this.createdAt = createdAt;
    }

    public UUID getAnalysisId() { return analysisId; }
    public String getMimeType() { return mimeType; }
    public byte[] getContent() { return content; }
    public Instant getCreatedAt() { return createdAt; }
}
