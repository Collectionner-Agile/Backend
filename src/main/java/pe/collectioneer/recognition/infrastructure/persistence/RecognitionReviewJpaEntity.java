package pe.collectioneer.recognition.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "recognition_reviews")
public class RecognitionReviewJpaEntity {

    @Id
    @Column(name = "analysis_id")
    private UUID analysisId;

    @Column(name = "decision", nullable = false, length = 20)
    private String decision;

    @Column(name = "label_slug", length = 60)
    private String labelSlug;

    @Column(name = "reviewer_id")
    private Long reviewerId;

    @Column(name = "note", length = 255)
    private String note;

    @Column(name = "reviewed_at", nullable = false)
    private Instant reviewedAt;

    protected RecognitionReviewJpaEntity() {
    }

    RecognitionReviewJpaEntity(UUID analysisId, String decision, String labelSlug, Long reviewerId, String note, Instant reviewedAt) {
        this.analysisId = analysisId;
        this.decision = decision;
        this.labelSlug = labelSlug;
        this.reviewerId = reviewerId;
        this.note = note;
        this.reviewedAt = reviewedAt;
    }

    public UUID getAnalysisId() { return analysisId; }
    public String getDecision() { return decision; }
    public String getLabelSlug() { return labelSlug; }
    public Long getReviewerId() { return reviewerId; }
    public String getNote() { return note; }
    public Instant getReviewedAt() { return reviewedAt; }
}
