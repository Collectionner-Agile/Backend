package pe.collectioneer.recognition.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "recognition_feedback")
public class RecognitionFeedbackJpaEntity {

    @Id
    @Column(name = "analysis_id")
    private UUID analysisId;

    @Column(nullable = false, length = 20)
    private String verdict;

    @Column(name = "collectible_id")
    private Long collectibleId;

    @Column(name = "corrected_name")
    private String correctedName;

    @Column(name = "corrected_category", length = 120)
    private String correctedCategory;

    @Column(nullable = false)
    private boolean implicit;

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(name = "corrected_category_slug", length = 60)
    private String correctedCategorySlug;

    protected RecognitionFeedbackJpaEntity() {
    }

    RecognitionFeedbackJpaEntity(UUID analysisId, String verdict, Long collectibleId, String correctedName,
                                 String correctedCategory, boolean implicit, Instant submittedAt,
                                 String correctedCategorySlug) {
        this.correctedCategorySlug = correctedCategorySlug;
        this.analysisId = analysisId;
        this.verdict = verdict;
        this.collectibleId = collectibleId;
        this.correctedName = correctedName;
        this.correctedCategory = correctedCategory;
        this.implicit = implicit;
        this.submittedAt = submittedAt;
    }

    public UUID getAnalysisId() { return analysisId; }
    public String getVerdict() { return verdict; }
    public Long getCollectibleId() { return collectibleId; }
    public String getCorrectedName() { return correctedName; }
    public String getCorrectedCategory() { return correctedCategory; }
    public boolean isImplicit() { return implicit; }
    public Instant getSubmittedAt() { return submittedAt; }
    public String getCorrectedCategorySlug() { return correctedCategorySlug; }
}
