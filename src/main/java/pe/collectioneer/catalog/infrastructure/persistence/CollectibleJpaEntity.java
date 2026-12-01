package pe.collectioneer.catalog.infrastructure.persistence;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import pe.collectioneer.catalog.domain.model.SearchText;

@Entity
@Table(name = "collectibles")
public class CollectibleJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @Column(name = "community_id")
    private Long communityId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "description", nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "estimated_value", nullable = false, precision = 12, scale = 2)
    private BigDecimal value;

    @Column(name = "category", length = 100)
    private String category;

    @Column(name = "era_year")
    private Integer eraYear;

    @Column(name = "condition_estimated")
    @JdbcTypeCode(SqlTypes.NUMERIC)
    private Double conditionEstimated;

    @Column(name = "primary_image_url", columnDefinition = "TEXT")
    private String primaryImageUrl;

    @Column(name = "is_linked_to_process", nullable = false)
    private boolean isLinkedToProcess;

    @Column(name = "active_auction_id")
    private Long activeAuctionId;

    // V17: the open fixed-price sale of this piece, if any.
    @Column(name = "active_sale_id")
    private Long activeSaleId;

    // V21: the pending exchange that offers this piece, if any.
    @Column(name = "active_exchange_id")
    private Long activeExchangeId;

    // V23: the AI condition score the piece was published with. Written once, never updated.
    @Column(name = "ai_condition_score", updatable = false)
    private Integer aiConditionScore;

    @Column(name = "ai_condition_assessed_at", updatable = false)
    private Instant aiConditionAssessedAt;

    // V24: the reference price that came with the score. Written once, like the score.
    @Column(name = "ai_price_min", updatable = false)
    private Integer aiPriceMin;

    @Column(name = "ai_price_max", updatable = false)
    private Integer aiPriceMax;

    @Column(name = "rating", nullable = false, precision = 3, scale = 2)
    private BigDecimal rating;

    @Column(name = "review_count", nullable = false)
    private int reviewCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Taxonomy entry resolved from {@code category} on every save; null when it matches none. */
    @Column(name = "category_id")
    private Long categoryId;

    /** Derived from name, description and category on every write; see {@link SearchText}. */
    @Column(name = "search_text", columnDefinition = "TEXT")
    private String searchText;

    public CollectibleJpaEntity() {
    }

    @PrePersist
    @PreUpdate
    public void refreshSearchText() {
        this.searchText = SearchText.of(name, description, category);
    }

    public String getSearchText() { return searchText; }
    public Long getCategoryId() { return categoryId; }
    public void setCategoryId(Long categoryId) { this.categoryId = categoryId; }

    public CollectibleJpaEntity(
            Long id,
            Long ownerId,
            Long communityId,
            String name,
            String description,
            BigDecimal value,
            String category,
            Integer eraYear,
            Double conditionEstimated,
            String primaryImageUrl,
            boolean isLinkedToProcess,
            Long activeAuctionId,
            BigDecimal rating,
            int reviewCount,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.ownerId = ownerId;
        this.communityId = communityId;
        this.name = name;
        this.description = description;
        this.value = value;
        this.category = category;
        this.eraYear = eraYear;
        this.conditionEstimated = conditionEstimated;
        this.primaryImageUrl = primaryImageUrl;
        this.isLinkedToProcess = isLinkedToProcess;
        this.activeAuctionId = activeAuctionId;
        this.rating = rating;
        this.reviewCount = reviewCount;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOwnerId() { return ownerId; }
    public void setOwnerId(Long ownerId) { this.ownerId = ownerId; }
    public Long getCommunityId() { return communityId; }
    public void setCommunityId(Long communityId) { this.communityId = communityId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public BigDecimal getValue() { return value; }
    public void setValue(BigDecimal value) { this.value = value; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public Integer getEraYear() { return eraYear; }
    public void setEraYear(Integer eraYear) { this.eraYear = eraYear; }
    public Double getConditionEstimated() { return conditionEstimated; }
    public void setConditionEstimated(Double conditionEstimated) { this.conditionEstimated = conditionEstimated; }
    public String getPrimaryImageUrl() { return primaryImageUrl; }
    public void setPrimaryImageUrl(String primaryImageUrl) { this.primaryImageUrl = primaryImageUrl; }
    public boolean isLinkedToProcess() { return isLinkedToProcess; }
    public void setLinkedToProcess(boolean linkedToProcess) { isLinkedToProcess = linkedToProcess; }
    public Long getActiveAuctionId() { return activeAuctionId; }
    public void setActiveAuctionId(Long activeAuctionId) { this.activeAuctionId = activeAuctionId; }
    public Long getActiveSaleId() { return activeSaleId; }
    public void setActiveSaleId(Long activeSaleId) { this.activeSaleId = activeSaleId; }
    public Long getActiveExchangeId() { return activeExchangeId; }
    public void setActiveExchangeId(Long activeExchangeId) { this.activeExchangeId = activeExchangeId; }
    public Integer getAiConditionScore() { return aiConditionScore; }
    public Instant getAiConditionAssessedAt() { return aiConditionAssessedAt; }
    public Integer getAiPriceMin() { return aiPriceMin; }
    public Integer getAiPriceMax() { return aiPriceMax; }
    public void setAiPrice(Integer min, Integer max) {
        this.aiPriceMin = min;
        this.aiPriceMax = max;
    }
    public void setAiCondition(Integer score, Instant assessedAt) {
        this.aiConditionScore = score;
        this.aiConditionAssessedAt = assessedAt;
    }
    public BigDecimal getRating() { return rating; }
    public void setRating(BigDecimal rating) { this.rating = rating; }
    public int getReviewCount() { return reviewCount; }
    public void setReviewCount(int reviewCount) { this.reviewCount = reviewCount; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
