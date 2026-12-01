package pe.collectioneer.recognition.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "condition_assessments")
public class ConditionAssessmentJpaEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "score", nullable = false)
    private int score;

    @Column(name = "observations", length = 500)
    private String observations;

    @Column(name = "model_version", length = 100)
    private String modelVersion;

    @Column(name = "assessed_at", nullable = false)
    private Instant assessedAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "collectible_id")
    private Long collectibleId;

    protected ConditionAssessmentJpaEntity() {
    }

    ConditionAssessmentJpaEntity(UUID id, Long userId, int score, String observations, String modelVersion,
                                 Instant assessedAt, Instant usedAt) {
        this.id = id;
        this.userId = userId;
        this.score = score;
        this.observations = observations;
        this.modelVersion = modelVersion;
        this.assessedAt = assessedAt;
        this.usedAt = usedAt;
    }

    public UUID getId() { return id; }
    public Long getUserId() { return userId; }
    public int getScore() { return score; }
    public String getObservations() { return observations; }
    public String getModelVersion() { return modelVersion; }
    public Instant getAssessedAt() { return assessedAt; }
    public Instant getUsedAt() { return usedAt; }
    public Long getCollectibleId() { return collectibleId; }
}
