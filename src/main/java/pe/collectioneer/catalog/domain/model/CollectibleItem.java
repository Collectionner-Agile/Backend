package pe.collectioneer.catalog.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class CollectibleItem {

    private Long id;
    private Long ownerId;
    private Long communityId;
    private String name;
    private String description;
    private BigDecimal value;
    private String category;
    private Integer eraYear;
    private Double conditionEstimated;
    private String primaryImageUrl;
    private boolean isLinkedToProcess;
    private Long activeAuctionId;
    private Long activeSaleId;
    private Long activeExchangeId;
    private AiCondition aiCondition;
    private RatingStats ratingStats;
    private List<String> completeness;
    private List<MediaAsset> mediaAssets;
    private Instant createdAt;
    private Instant updatedAt;

    public CollectibleItem(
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
            RatingStats ratingStats,
            List<String> completeness,
            List<MediaAsset> mediaAssets,
            Instant createdAt,
            Instant updatedAt) {

        if (name == null || name.isBlank()) {
            throw new BusinessRuleValidationException("El título del coleccionable no puede estar vacío.", "INVALID_COLLECTIBLE_NAME");
        }
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleValidationException("El valor o precio estimado debe ser mayor o igual a cero.", "INVALID_COLLECTIBLE_VALUE");
        }

        this.id = id;
        this.ownerId = ownerId;
        this.communityId = communityId;
        this.name = name.trim();
        this.description = description != null ? description.trim() : "";
        this.value = value;
        this.category = category != null ? category.trim() : "Varios";
        this.eraYear = eraYear;
        this.conditionEstimated = conditionEstimated;
        this.primaryImageUrl = primaryImageUrl;
        this.isLinkedToProcess = isLinkedToProcess;
        this.activeAuctionId = activeAuctionId;
        this.ratingStats = ratingStats != null ? ratingStats : RatingStats.defaultNew();
        this.completeness = completeness != null ? new ArrayList<>(completeness) : new ArrayList<>();
        this.mediaAssets = mediaAssets != null ? new ArrayList<>(mediaAssets) : new ArrayList<>();
        this.createdAt = createdAt != null ? createdAt : Instant.now();
        this.updatedAt = updatedAt != null ? updatedAt : Instant.now();
    }

    public static CollectibleItem createNew(
            Long ownerId,
            Long communityId,
            String name,
            String description,
            BigDecimal value,
            String category,
            Integer eraYear,
            String primaryImageUrl) {

        Instant now = Instant.now();
        return new CollectibleItem(
                null,
                ownerId,
                communityId,
                name,
                description,
                value,
                category,
                eraYear,
                null,
                primaryImageUrl,
                false,
                null,
                RatingStats.defaultNew(),
                new ArrayList<>(),
                new ArrayList<>(),
                now,
                now
        );
    }

    public void linkToAuction(Long auctionId) {
        if (this.isLinkedToProcess) {
            throw new BusinessRuleValidationException("La pieza ya se encuentra vinculada a una subasta, venta o intercambio en curso.", "ALREADY_IN_PROCESS");
        }
        this.isLinkedToProcess = true;
        this.activeAuctionId = auctionId;
        this.updatedAt = Instant.now();
    }

    public void unlinkFromAuction() {
        this.isLinkedToProcess = false;
        this.activeAuctionId = null;
        this.updatedAt = Instant.now();
    }

    /** Blocks the piece for a fixed-price sale; like an auction, only one process at a time. */
    public void linkToSale(Long saleId) {
        if (this.isLinkedToProcess) {
            throw new BusinessRuleValidationException("La pieza ya se encuentra vinculada a una subasta, venta o intercambio en curso.", "ALREADY_IN_PROCESS");
        }
        this.isLinkedToProcess = true;
        this.activeSaleId = saleId;
        this.updatedAt = Instant.now();
    }

    /** Frees the piece when its sale ends; does nothing if the piece is tied to another process. */
    public void unlinkFromSale(Long saleId) {
        if (saleId == null || !saleId.equals(this.activeSaleId)) return;
        this.isLinkedToProcess = false;
        this.activeSaleId = null;
        this.updatedAt = Instant.now();
    }

    /** Commits the piece to the pending exchange that offers it; like a sale, only one process at a time. */
    public void linkToExchange(Long exchangeId) {
        if (this.isLinkedToProcess) {
            throw new BusinessRuleValidationException("La pieza ya se encuentra vinculada a una subasta, venta o intercambio en curso.", "ALREADY_IN_PROCESS");
        }
        this.isLinkedToProcess = true;
        this.activeExchangeId = exchangeId;
        this.updatedAt = Instant.now();
    }

    /** Frees the piece when its exchange ends; does nothing if the piece is tied to another process. */
    public void unlinkFromExchange(Long exchangeId) {
        if (exchangeId == null || !exchangeId.equals(this.activeExchangeId)) return;
        this.isLinkedToProcess = false;
        this.activeExchangeId = null;
        this.updatedAt = Instant.now();
    }

    /** A completed sale or an accepted exchange hands the piece to its new owner. */
    public void transferTo(Long newOwnerId) {
        if (newOwnerId == null) {
            throw new BusinessRuleValidationException("La pieza necesita un nuevo propietario.", "INVALID_OWNER");
        }
        this.ownerId = newOwnerId;
        this.updatedAt = Instant.now();
    }

    /** Used when rebuilding a stored piece. */
    public void restoreActiveSaleId(Long activeSaleId) {
        this.activeSaleId = activeSaleId;
    }

    /** Used when rebuilding a stored piece. */
    public void restoreActiveExchangeId(Long activeExchangeId) {
        this.activeExchangeId = activeExchangeId;
    }

    /** The AI condition score the piece is published with, or the stored one. Nothing replaces it. */
    public void attachAiCondition(AiCondition condition) {
        if (this.aiCondition != null) {
            throw new IllegalStateException("The AI condition score of a piece never changes");
        }
        this.aiCondition = condition;
    }

    public void updateDetails(String name, String description, BigDecimal value, String category, Integer eraYear, String primaryImageUrl) {
        if (name == null || name.isBlank()) {
            throw new BusinessRuleValidationException("El título del coleccionable no puede estar vacío.", "INVALID_COLLECTIBLE_NAME");
        }
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleValidationException("El valor o precio estimado debe ser mayor o igual a cero.", "INVALID_COLLECTIBLE_VALUE");
        }
        this.name = name.trim();
        this.description = description != null ? description.trim() : "";
        this.value = value;
        this.category = category != null ? category.trim() : "Varios";
        this.eraYear = eraYear;
        if (primaryImageUrl != null && !primaryImageUrl.isBlank()) {
            this.primaryImageUrl = primaryImageUrl;
        }
        this.updatedAt = Instant.now();
    }

    public void recordReview(int rating) {
        this.ratingStats = this.ratingStats.addReview(rating);
        this.updatedAt = Instant.now();
    }

    public void setRatingStats(RatingStats ratingStats) {
        this.ratingStats = ratingStats != null ? ratingStats : RatingStats.defaultNew();
        this.updatedAt = Instant.now();
    }

    public void addMediaAsset(MediaAsset asset) {
        this.mediaAssets.add(asset);
        if (this.primaryImageUrl == null || this.primaryImageUrl.isBlank()) {
            this.primaryImageUrl = asset.getMediaUrl();
        }
        this.updatedAt = Instant.now();
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getOwnerId() { return ownerId; }
    public Long getCommunityId() { return communityId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public BigDecimal getValue() { return value; }
    public String getCategory() { return category; }
    public Integer getEraYear() { return eraYear; }
    public Double getConditionEstimated() { return conditionEstimated; }
    public String getPrimaryImageUrl() { return primaryImageUrl; }
    public boolean isLinkedToProcess() { return isLinkedToProcess; }
    public Long getActiveAuctionId() { return activeAuctionId; }
    public Long getActiveSaleId() { return activeSaleId; }
    public Long getActiveExchangeId() { return activeExchangeId; }
    public AiCondition getAiCondition() { return aiCondition; }
    public RatingStats getRatingStats() { return ratingStats; }
    public List<String> getCompleteness() { return Collections.unmodifiableList(completeness); }
    public List<MediaAsset> getMediaAssets() { return Collections.unmodifiableList(mediaAssets); }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
