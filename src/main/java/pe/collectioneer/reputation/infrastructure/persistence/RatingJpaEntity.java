package pe.collectioneer.reputation.infrastructure.persistence;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "ratings", uniqueConstraints = @UniqueConstraint(
        name = RatingJpaEntity.ONE_PER_OPERATION, columnNames = {"operation_type", "operation_id", "rater_id"}))
public class RatingJpaEntity {

    static final String ONE_PER_OPERATION = "uk_ratings_operation_rater";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "operation_type", nullable = false, length = 10)
    private String operationType;

    @Column(name = "operation_id", nullable = false)
    private Long operationId;

    @Column(name = "rater_id", nullable = false)
    private Long raterId;

    @Column(name = "rated_id", nullable = false)
    private Long ratedId;

    @Column(name = "score", nullable = false)
    private int score;

    @Column(name = "comment", length = 500)
    private String comment;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected RatingJpaEntity() {
    }

    RatingJpaEntity(Long id, String operationType, Long operationId, Long raterId, Long ratedId, int score,
                    String comment, Instant createdAt, Instant updatedAt, Long version) {
        this.id = id;
        this.operationType = operationType;
        this.operationId = operationId;
        this.raterId = raterId;
        this.ratedId = ratedId;
        this.score = score;
        this.comment = comment;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.version = version;
    }

    public Long getId() { return id; }
    public String getOperationType() { return operationType; }
    public Long getOperationId() { return operationId; }
    public Long getRaterId() { return raterId; }
    public Long getRatedId() { return ratedId; }
    public int getScore() { return score; }
    public String getComment() { return comment; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
