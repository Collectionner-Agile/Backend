package pe.collectioneer.recognition.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * What one analysis concluded, kept so that later feedback and listings can be tied to it. The
 * photo itself is stored separately, and only with the user's training consent.
 */
public record RecognitionAnalysis(
        UUID id,
        Long userId,
        boolean detected,
        String productName,
        String category,
        String catalogCategory,
        String brand,
        String model,
        Double confidence,
        Long matchedCollectibleId,
        String purchaseStatus,
        String modelVersion,
        boolean trainingConsent,
        Long publishedCollectibleId,
        Instant analyzedAt,
        String categorySlug,
        Telemetry telemetry
) {
    /**
     * How the analysis was produced: prompt version, vision latency and token usage (V12), and the
     * image embedding model whose visual search took part in the match (V13; null = text only).
     */
    public record Telemetry(String promptVersion, Integer latencyMs, Integer inputTokens, Integer outputTokens,
                            String visualModel) {
        public static final Telemetry NONE = new Telemetry(null, null, null, null, null);

        public Telemetry(String promptVersion, Integer latencyMs, Integer inputTokens, Integer outputTokens) {
            this(promptVersion, latencyMs, inputTokens, outputTokens, null);
        }
    }

    public RecognitionAnalysis {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(purchaseStatus, "purchaseStatus");
        Objects.requireNonNull(analyzedAt, "analyzedAt");
        // Model output is free text: cap it to the column sizes so recording never fails on length.
        productName = cap(productName, 255);
        category = cap(category, 120);
        catalogCategory = cap(catalogCategory, 120);
        brand = cap(brand, 120);
        model = cap(model, 120);
        modelVersion = cap(modelVersion, 80);
        telemetry = telemetry == null ? Telemetry.NONE : telemetry;
    }

    public RecognitionAnalysis(UUID id, Long userId, boolean detected, String productName, String category,
                               String catalogCategory, String brand, String model, Double confidence,
                               Long matchedCollectibleId, String purchaseStatus, String modelVersion,
                               boolean trainingConsent, Long publishedCollectibleId, Instant analyzedAt) {
        this(id, userId, detected, productName, category, catalogCategory, brand, model, confidence, matchedCollectibleId,
                purchaseStatus, modelVersion, trainingConsent, publishedCollectibleId, analyzedAt, null, Telemetry.NONE);
    }

    public RecognitionAnalysis(UUID id, Long userId, boolean detected, String productName, String category,
                               String catalogCategory, String brand, String model, Double confidence,
                               Long matchedCollectibleId, String purchaseStatus, String modelVersion,
                               boolean trainingConsent, Long publishedCollectibleId, Instant analyzedAt,
                               String categorySlug) {
        this(id, userId, detected, productName, category, catalogCategory, brand, model, confidence, matchedCollectibleId,
                purchaseStatus, modelVersion, trainingConsent, publishedCollectibleId, analyzedAt, categorySlug, Telemetry.NONE);
    }

    private static String cap(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    public boolean belongsTo(Long candidateUserId) {
        return userId.equals(candidateUserId);
    }
}
