package pe.collectioneer.recognition.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "recognition_analyses")
public class RecognitionAnalysisJpaEntity {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false)
    private boolean detected;

    @Column(name = "product_name")
    private String productName;

    @Column(length = 120)
    private String category;

    @Column(name = "catalog_category", length = 120)
    private String catalogCategory;

    @Column(length = 120)
    private String brand;

    @Column(length = 120)
    private String model;

    private Double confidence;

    @Column(name = "matched_collectible_id")
    private Long matchedCollectibleId;

    @Column(name = "purchase_status", nullable = false, length = 40)
    private String purchaseStatus;

    @Column(name = "model_version", length = 80)
    private String modelVersion;

    @Column(name = "training_consent", nullable = false)
    private boolean trainingConsent;

    @Column(name = "published_collectible_id")
    private Long publishedCollectibleId;

    @Column(name = "analyzed_at", nullable = false)
    private Instant analyzedAt;

    /** Taxonomy slug the model's catalogue category resolved to (V11); null when none. */
    @Column(name = "category_slug", length = 60)
    private String categorySlug;

    protected RecognitionAnalysisJpaEntity() {
    }

    RecognitionAnalysisJpaEntity(UUID id, Long userId, boolean detected, String productName, String category,
                                 String catalogCategory, String brand, String model, Double confidence,
                                 Long matchedCollectibleId, String purchaseStatus, String modelVersion,
                                 boolean trainingConsent, Long publishedCollectibleId, Instant analyzedAt,
                                 String categorySlug) {
        this.categorySlug = categorySlug;
        this.id = id;
        this.userId = userId;
        this.detected = detected;
        this.productName = productName;
        this.category = category;
        this.catalogCategory = catalogCategory;
        this.brand = brand;
        this.model = model;
        this.confidence = confidence;
        this.matchedCollectibleId = matchedCollectibleId;
        this.purchaseStatus = purchaseStatus;
        this.modelVersion = modelVersion;
        this.trainingConsent = trainingConsent;
        this.publishedCollectibleId = publishedCollectibleId;
        this.analyzedAt = analyzedAt;
    }

    public UUID getId() { return id; }
    public Long getUserId() { return userId; }
    public boolean isDetected() { return detected; }
    public String getProductName() { return productName; }
    public String getCategory() { return category; }
    public String getCatalogCategory() { return catalogCategory; }
    public String getBrand() { return brand; }
    public String getModel() { return model; }
    public Double getConfidence() { return confidence; }
    public Long getMatchedCollectibleId() { return matchedCollectibleId; }
    public String getPurchaseStatus() { return purchaseStatus; }
    public String getModelVersion() { return modelVersion; }
    public boolean isTrainingConsent() { return trainingConsent; }
    public Long getPublishedCollectibleId() { return publishedCollectibleId; }
    public Instant getAnalyzedAt() { return analyzedAt; }
    public String getCategorySlug() { return categorySlug; }

    void setPublishedCollectibleId(Long publishedCollectibleId) {
        this.publishedCollectibleId = publishedCollectibleId;
    }
}
