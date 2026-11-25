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
    // Null once the photo lives in object storage (V10).
    @Column(columnDefinition = "bytea")
    private byte[] content;

    @Column(name = "storage_key", length = 200)
    private String storageKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected RecognitionTrainingImageJpaEntity() {
    }

    RecognitionTrainingImageJpaEntity(UUID analysisId, String mimeType, byte[] content, String storageKey, Instant createdAt) {
        this.analysisId = analysisId;
        this.mimeType = mimeType;
        this.content = content;
        this.storageKey = storageKey;
        this.createdAt = createdAt;
    }

    void moveToStorage(String key) {
        this.storageKey = key;
        this.content = null;
    }

    public UUID getAnalysisId() { return analysisId; }
    public String getMimeType() { return mimeType; }
    public byte[] getContent() { return content; }
    public String getStorageKey() { return storageKey; }
    public Instant getCreatedAt() { return createdAt; }
}
