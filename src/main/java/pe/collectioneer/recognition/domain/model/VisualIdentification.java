package pe.collectioneer.recognition.domain.model;

import java.util.List;

/**
 * What a vision model could establish from a photograph. Every field is visual evidence only:
 * it never carries stock, price or authorization to sell.
 */
public record VisualIdentification(
        boolean detected,
        boolean collectible,
        String productName,
        String category,
        String catalogCategory,
        String brand,
        String model,
        List<String> visibleText,
        List<ProductAttribute> attributes,
        Double confidence,
        List<String> ambiguities,
        List<String> searchKeywords,
        boolean imageUsable,
        String modelVersion,
        // Which prompt produced this and what it cost; null when the adapter cannot tell.
        String promptVersion,
        Integer inputTokens,
        Integer outputTokens
) {
    public VisualIdentification(boolean detected, boolean collectible, String productName, String category,
                                String catalogCategory, String brand, String model, List<String> visibleText,
                                List<ProductAttribute> attributes, Double confidence, List<String> ambiguities,
                                List<String> searchKeywords, boolean imageUsable, String modelVersion) {
        this(detected, collectible, productName, category, catalogCategory, brand, model, visibleText, attributes,
                confidence, ambiguities, searchKeywords, imageUsable, modelVersion, null, null, null);
    }

    public VisualIdentification {
        visibleText = visibleText == null ? List.of() : List.copyOf(visibleText);
        attributes = attributes == null ? List.of() : List.copyOf(attributes);
        ambiguities = ambiguities == null ? List.of() : List.copyOf(ambiguities);
        searchKeywords = searchKeywords == null ? List.of() : List.copyOf(searchKeywords);
        if (confidence != null && (confidence.isNaN() || confidence < 0 || confidence > 1)) {
            confidence = null;
        }
    }

    /** Same evidence with the catalogue category replaced, e.g. by its resolved taxonomy slug. */
    public VisualIdentification withCatalogCategory(String value) {
        return new VisualIdentification(detected, collectible, productName, category, value, brand, model, visibleText,
                attributes, confidence, ambiguities, searchKeywords, imageUsable, modelVersion, promptVersion,
                inputTokens, outputTokens);
    }
}
