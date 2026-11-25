package pe.collectioneer.recognition.domain.model;

import java.time.Instant;

/** One analysis reduced to what the quality dashboard aggregates; no user data. */
public record MetricsRow(
        Instant analyzedAt,
        String categorySlug,
        String purchaseStatus,
        Double confidence,
        Integer latencyMs,
        Integer inputTokens,
        Integer outputTokens,
        String modelVersion,
        String promptVersion,
        boolean trainingConsent,
        boolean detected,
        String verdict,
        String reviewDecision,
        String visualModel
) {
    public MetricsRow(Instant analyzedAt, String categorySlug, String purchaseStatus, Double confidence,
                      Integer latencyMs, Integer inputTokens, Integer outputTokens, String modelVersion,
                      String promptVersion, boolean trainingConsent, boolean detected, String verdict,
                      String reviewDecision) {
        this(analyzedAt, categorySlug, purchaseStatus, confidence, latencyMs, inputTokens, outputTokens, modelVersion,
                promptVersion, trainingConsent, detected, verdict, reviewDecision, null);
    }
}
