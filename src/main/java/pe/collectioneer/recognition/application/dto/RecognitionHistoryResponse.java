package pe.collectioneer.recognition.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionFeedback;

import java.util.List;

/**
 * Mobile contract for GET /api/v1/recognition/history: the user's own analyses, newest first,
 * so the history survives reinstalling the app. Photos are never returned.
 */
public record RecognitionHistoryResponse(
        List<Item> items,
        int page,
        int size,
        @JsonProperty("has_more") boolean hasMore
) {

    public record Item(
            @JsonProperty("analysis_id") String analysisId,
            boolean detected,
            @JsonProperty("product_name") String productName,
            String category,
            @JsonProperty("catalog_category") String catalogCategory,
            String brand,
            String model,
            Double confidence,
            @JsonProperty("matched_collectible_id") Long matchedCollectibleId,
            @JsonProperty("published_collectible_id") Long publishedCollectibleId,
            @JsonProperty("purchase_status") String purchaseStatus,
            @JsonProperty("model_version") String modelVersion,
            @JsonProperty("analyzed_at") String analyzedAt,
            @JsonProperty("training_consent") boolean trainingConsent,
            @JsonProperty("photo_kept") boolean photoKept,
            Feedback feedback
    ) {
        public static Item from(RecognitionAnalysis analysis, RecognitionFeedback feedback, boolean photoKept) {
            return new Item(
                    analysis.id().toString(),
                    analysis.detected(),
                    analysis.productName(),
                    analysis.category(),
                    analysis.catalogCategory(),
                    analysis.brand(),
                    analysis.model(),
                    analysis.confidence(),
                    analysis.matchedCollectibleId(),
                    analysis.publishedCollectibleId(),
                    analysis.purchaseStatus(),
                    analysis.modelVersion(),
                    analysis.analyzedAt().toString(),
                    analysis.trainingConsent(),
                    photoKept,
                    feedback == null ? null : Feedback.from(feedback));
        }
    }

    public record Feedback(
            String verdict,
            @JsonProperty("collectible_id") Long collectibleId,
            @JsonProperty("corrected_category") String correctedCategory,
            boolean implicit,
            @JsonProperty("submitted_at") String submittedAt
    ) {
        static Feedback from(RecognitionFeedback feedback) {
            return new Feedback(
                    feedback.verdict().wire(),
                    feedback.collectibleId(),
                    feedback.correctedCategory(),
                    feedback.implicit(),
                    feedback.submittedAt().toString());
        }
    }
}
