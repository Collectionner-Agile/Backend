package pe.collectioneer.recognition.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "recognition_idempotency")
public class RecognitionIdempotencyJpaEntity {

    /** "{userId}:{Idempotency-Key}"; the key is at most 64 characters. */
    @Id
    @Column(name = "cache_key", length = 100)
    private String cacheKey;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "response", nullable = false, columnDefinition = "TEXT")
    private String response;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    protected RecognitionIdempotencyJpaEntity() {
    }

    RecognitionIdempotencyJpaEntity(String cacheKey, Long userId, String response, Instant expiresAt) {
        this.cacheKey = cacheKey;
        this.userId = userId;
        this.response = response;
        this.expiresAt = expiresAt;
    }

    public String getCacheKey() { return cacheKey; }
    public Long getUserId() { return userId; }
    public String getResponse() { return response; }
    public Instant getExpiresAt() { return expiresAt; }
}
