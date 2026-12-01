package pe.collectioneer.catalog.application.dto;

import pe.collectioneer.catalog.domain.model.AiCondition;
import pe.collectioneer.shared.domain.PriceEstimate;
import pe.collectioneer.catalog.domain.model.CollectibleItem;

import java.math.BigDecimal;
import java.util.List;

public record CollectibleResponse(
        Long id,
        String name,
        Long ownerId,
        String ownerName,
        BigDecimal value,
        String description,
        boolean isLinkedToProcess,
        Long auctionId,
        Long saleId,
        Long exchangeId,
        Double rating,
        Integer reviewCount,
        String createdAt,
        String updatedAt,
        String category,
        Integer eraYear,
        Double conditionEstimated,
        List<String> completeness,
        List<MediaAssetResponse> media,
        String primaryImageUrl,
        // HU11: null means "No valorizado por IA".
        AiConditionResponse aiCondition
) {
    public record PriceEstimateResponse(int min, int max, String currency) {
        static PriceEstimateResponse fromDomain(PriceEstimate price) {
            return price == null ? null : new PriceEstimateResponse(price.min(), price.max(), PriceEstimate.CURRENCY);
        }
    }

    public record AiConditionResponse(int score, String label, String assessedAt, PriceEstimateResponse priceEstimate) {
        static AiConditionResponse fromDomain(AiCondition condition) {
            return condition == null ? null : new AiConditionResponse(
                    condition.grade().score(), condition.grade().label(), condition.assessedAt().toString(),
                    PriceEstimateResponse.fromDomain(condition.price()));
        }
    }

    public static CollectibleResponse fromDomain(CollectibleItem item, String ownerName) {
        List<MediaAssetResponse> mediaList = item.getMediaAssets().stream()
                .map(MediaAssetResponse::fromDomain)
                .toList();

        return new CollectibleResponse(
                item.getId(),
                item.getName(),
                item.getOwnerId(),
                ownerName != null ? ownerName : "collector_" + item.getOwnerId(),
                item.getValue(),
                item.getDescription(),
                item.isLinkedToProcess(),
                item.getActiveAuctionId(),
                item.getActiveSaleId(),
                item.getActiveExchangeId(),
                item.getRatingStats().averageRating(),
                item.getRatingStats().totalReviews(),
                item.getCreatedAt() != null ? item.getCreatedAt().toString() : null,
                item.getUpdatedAt() != null ? item.getUpdatedAt().toString() : null,
                item.getCategory(),
                item.getEraYear(),
                item.getConditionEstimated(),
                item.getCompleteness(),
                mediaList,
                item.getPrimaryImageUrl(),
                AiConditionResponse.fromDomain(item.getAiCondition())
        );
    }
}
