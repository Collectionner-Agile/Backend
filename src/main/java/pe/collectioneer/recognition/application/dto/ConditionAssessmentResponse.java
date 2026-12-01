package pe.collectioneer.recognition.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import pe.collectioneer.recognition.domain.model.ConditionAssessment;

/** snake_case, like the rest of this module. */
public record ConditionAssessmentResponse(
        @JsonProperty("assessment_id") String assessmentId,
        int score,
        String label,
        String observations,
        @JsonProperty("model_version") String modelVersion,
        @JsonProperty("assessed_at") String assessedAt
) {
    public static ConditionAssessmentResponse from(ConditionAssessment assessment) {
        return new ConditionAssessmentResponse(
                assessment.id().toString(),
                assessment.grade().score(),
                assessment.grade().label(),
                assessment.observations(),
                assessment.modelVersion(),
                assessment.assessedAt().toString());
    }
}
