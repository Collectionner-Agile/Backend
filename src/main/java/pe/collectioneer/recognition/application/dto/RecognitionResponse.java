package pe.collectioneer.recognition.application.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import pe.collectioneer.recognition.domain.model.RecognitionThresholds;
import pe.collectioneer.recognition.domain.model.CatalogMatch;
import pe.collectioneer.recognition.domain.model.ProductAttribute;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mobile contract for a recognition result. snake_case keeps it aligned with the documented
 * schema; values come from the vision model (visual evidence) plus catalogue rules (commercial
 * state). Nothing here is a confirmation of stock or sale.
 */
public record RecognitionResponse(
        @JsonProperty("analysis_id") String analysisId,
        boolean detected,
        @JsonProperty("product_name") String productName,
        String category,
        @JsonProperty("catalog_category") String catalogCategory,
        String brand,
        String model,
        Map<String, String> attributes,
        @JsonProperty("visible_text") List<String> visibleText,
        Double confidence,
        List<String> ambiguities,
        @JsonProperty("catalog_match") Match catalogMatch,
        List<Match> alternatives,
        @JsonProperty("purchase_status") String purchaseStatus,
        @JsonProperty("reason_code") String reasonCode,
        String reason,
        @JsonProperty("suggested_action") String suggestedAction,
        @JsonProperty("model_version") String modelVersion,
        @JsonProperty("analyzed_at") String analyzedAt,
        // Taxonomy slug of catalog_category (GET /api/v1/categories); null when it maps to none.
        @JsonProperty("category_slug") String categorySlug,
        // Administrators only, on request: raw signals for evaluation and threshold calibration.
        @JsonInclude(JsonInclude.Include.NON_NULL) Diagnostics diagnostics
) {
    public RecognitionResponse withDiagnostics(Diagnostics value) {
        return new RecognitionResponse(analysisId, detected, productName, category, catalogCategory, brand, model,
                attributes, visibleText, confidence, ambiguities, catalogMatch, alternatives, purchaseStatus, reasonCode,
                reason, suggestedAction, modelVersion, analyzedAt, categorySlug, value);
    }

    public record Diagnostics(
            @JsonProperty("prompt_version") String promptVersion,
            @JsonProperty("latency_ms") Integer latencyMs,
            @JsonProperty("input_tokens") Integer inputTokens,
            @JsonProperty("output_tokens") Integer outputTokens,
            @JsonProperty("image_usable") boolean imageUsable,
            boolean detected,
            @JsonProperty("is_collectible") boolean collectible,
            @JsonProperty("shortlist_size") int shortlistSize,
            Thresholds thresholds,
            List<Candidate> candidates
    ) {
    }

    public record Thresholds(
            @JsonProperty("min_confidence") double minConfidence,
            @JsonProperty("strong_match") double strongMatch,
            @JsonProperty("min_margin") double minMargin,
            @JsonProperty("min_match_score") double minMatchScore
    ) {
        public static Thresholds from(RecognitionThresholds t) {
            return new Thresholds(t.minConfidence(), t.strongMatch(), t.minMargin(), t.minMatchScore());
        }
    }

    /** A ranked record before the minimum score is applied. */
    public record Candidate(
            @JsonProperty("collectible_id") Long collectibleId,
            String name,
            @JsonProperty("category_slug") String categorySlug,
            double score
    ) {
        public static Candidate from(CatalogMatch match) {
            return new Candidate(match.candidate().collectibleId(), match.candidate().name(),
                    match.candidate().categorySlug(), match.score());
        }
    }

    public record Match(
            @JsonProperty("collectible_id") Long collectibleId,
            String name,
            String category,
            @JsonProperty("image_url") String imageUrl,
            double score,
            @JsonProperty("auction_id") Long auctionId,
            @JsonProperty("auction_open") boolean auctionOpen
    ) {
        public static Match from(CatalogMatch match) {
            return new Match(
                    match.candidate().collectibleId(),
                    match.candidate().name(),
                    match.candidate().category(),
                    match.candidate().imageUrl(),
                    match.score(),
                    match.candidate().openAuctionId(),
                    match.candidate().auctionOpen());
        }
    }

    public static Map<String, String> attributeMap(List<ProductAttribute> attributes) {
        Map<String, String> map = new LinkedHashMap<>();
        for (ProductAttribute attribute : attributes) {
            if (attribute.name() != null && !attribute.name().isBlank() && attribute.value() != null && !attribute.value().isBlank()) {
                map.putIfAbsent(attribute.name().trim(), attribute.value().trim());
            }
        }
        return map;
    }
}
