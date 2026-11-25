package pe.collectioneer.recognition.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;

/** Curator's verdict: PUT /api/v1/admin/recognition/{analysis_id}/review. */
public record ReviewRequest(
        @NotBlank(message = "decision es obligatorio.")
        String decision,
        @JsonProperty("label_slug") String labelSlug,
        String note
) {
}
