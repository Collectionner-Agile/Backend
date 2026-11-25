package pe.collectioneer.recognition.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionFeedback;
import pe.collectioneer.recognition.domain.model.RecognitionReview;
import pe.collectioneer.recognition.domain.service.LabelSuggester;

import java.util.List;
import java.util.Locale;

/**
 * Curation queue page (admin). Carries what a curator needs to label a photo and nothing that
 * identifies the person who took it.
 */
public record ReviewQueueResponse(
        String status,
        List<Item> items,
        int page,
        int size,
        @JsonProperty("has_more") boolean hasMore
) {

    public record Item(
            @JsonProperty("analysis_id") String analysisId,
            @JsonProperty("analyzed_at") String analyzedAt,
            @JsonProperty("product_name") String productName,
            @JsonProperty("model_category") String modelCategory,
            @JsonProperty("predicted_slug") String predictedSlug,
            Double confidence,
            @JsonProperty("model_version") String modelVersion,
            @JsonProperty("matched_collectible_id") Long matchedCollectibleId,
            @JsonProperty("published_collectible_id") Long publishedCollectibleId,
            Feedback feedback,
            @JsonProperty("suggested_label") String suggestedLabel,
            @JsonProperty("suggestion_source") String suggestionSource,
            String priority,
            @JsonProperty("photo_url") String photoUrl,
            Review review
    ) {
        public static Item from(RecognitionAnalysis analysis, RecognitionFeedback feedback, RecognitionReview review,
                                LabelSuggester.Suggestion suggestion, LabelSuggester.Priority priority) {
            String id = analysis.id().toString();
            return new Item(
                    id,
                    analysis.analyzedAt().toString(),
                    analysis.productName(),
                    analysis.category(),
                    analysis.categorySlug(),
                    analysis.confidence(),
                    analysis.modelVersion(),
                    analysis.matchedCollectibleId(),
                    analysis.publishedCollectibleId(),
                    feedback == null ? null : Feedback.from(feedback),
                    suggestion.slug(),
                    suggestion.source(),
                    priority.name().toLowerCase(Locale.ROOT),
                    "/api/v1/admin/recognition/" + id + "/photo",
                    review == null ? null : Review.from(review));
        }
    }

    public record Feedback(
            String verdict,
            @JsonProperty("collectible_id") Long collectibleId,
            @JsonProperty("corrected_name") String correctedName,
            @JsonProperty("corrected_category") String correctedCategory,
            @JsonProperty("corrected_category_slug") String correctedCategorySlug,
            boolean implicit
    ) {
        static Feedback from(RecognitionFeedback f) {
            return new Feedback(f.verdict().wire(), f.collectibleId(), f.correctedName(), f.correctedCategory(),
                    f.correctedCategorySlug(), f.implicit());
        }
    }

    public record Review(
            String decision,
            @JsonProperty("label_slug") String labelSlug,
            String note,
            @JsonProperty("reviewed_at") String reviewedAt
    ) {
        public static Review from(RecognitionReview r) {
            return new Review(r.decision().wire(), r.labelSlug(), r.note(), r.reviewedAt().toString());
        }
    }
}
