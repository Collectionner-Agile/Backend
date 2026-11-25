package pe.collectioneer.recognition.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/** Quality dashboard (admin): what recognition did and how users and curators judged it. */
public record RecognitionMetricsResponse(
        String from,
        String to,
        boolean truncated,
        @JsonProperty("cost_configured") boolean costConfigured,
        Bucket totals,
        List<Bucket> weeks,
        List<Bucket> categories,
        List<Bucket> versions
) {

    /**
     * Counts for one group of analyses. Rates are null when their denominator is zero.
     *
     * @param key           ISO week start (yyyy-MM-dd), category slug, or "model · prompt"
     * @param abstentionRate share of analyses that asked for another photo or a manual check
     * @param userAccuracy  share of answered "¿Acertamos?" that said yes (correct or chose a match)
     */
    public record Bucket(
            String key,
            int analyses,
            int detected,
            int consented,
            @JsonProperty("matched") int matched,
            @JsonProperty("not_in_catalog") int notInCatalog,
            int abstentions,
            int unsupported,
            @JsonProperty("abstention_rate") Double abstentionRate,
            int answered,
            @JsonProperty("user_correct") int userCorrect,
            @JsonProperty("user_incorrect") int userIncorrect,
            @JsonProperty("user_accuracy") Double userAccuracy,
            @JsonProperty("reviews_accepted") int reviewsAccepted,
            @JsonProperty("reviews_corrected") int reviewsCorrected,
            @JsonProperty("reviews_discarded") int reviewsDiscarded,
            @JsonProperty("mean_confidence") Double meanConfidence,
            @JsonProperty("latency_p50_ms") Integer latencyP50Ms,
            @JsonProperty("latency_p95_ms") Integer latencyP95Ms,
            @JsonProperty("input_tokens") long inputTokens,
            @JsonProperty("output_tokens") long outputTokens,
            @JsonProperty("estimated_cost_usd") Double estimatedCostUsd
    ) {
    }
}
