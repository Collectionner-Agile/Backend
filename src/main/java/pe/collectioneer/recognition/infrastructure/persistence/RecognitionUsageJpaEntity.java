package pe.collectioneer.recognition.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "recognition_usage")
public class RecognitionUsageJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "used_at", nullable = false)
    private Instant usedAt;

    protected RecognitionUsageJpaEntity() {
    }

    RecognitionUsageJpaEntity(Long userId, Instant usedAt) {
        this.userId = userId;
        this.usedAt = usedAt;
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public Instant getUsedAt() { return usedAt; }
}
