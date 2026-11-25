package pe.collectioneer.recognition.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;

/** Mobile contract for POST /api/v1/recognition/{analysis_id}/feedback (snake_case, like the result). */
public record RecognitionFeedbackRequest(
        @NotBlank(message = "verdict es obligatorio.")
        String verdict,
        @JsonProperty("collectible_id") Long collectibleId,
        @JsonProperty("corrected_name") String correctedName,
        @JsonProperty("corrected_category") String correctedCategory,
        Boolean implicit,
        // Taxonomy slug picked from GET /api/v1/categories; preferred over the free text.
        @JsonProperty("corrected_category_slug") String correctedCategorySlug
) {
    public RecognitionFeedbackRequest(String verdict, Long collectibleId, String correctedName, String correctedCategory, Boolean implicit) {
        this(verdict, collectibleId, correctedName, correctedCategory, implicit, null);
    }
}
