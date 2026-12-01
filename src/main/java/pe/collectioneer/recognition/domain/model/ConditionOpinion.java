package pe.collectioneer.recognition.domain.model;

/**
 * What the model answered, not yet trusted.
 *
 * @param score        the score exactly as the model gave it; null when it could not judge the photos
 * @param observations what it saw, or null
 */
public record ConditionOpinion(String score, String observations, String modelVersion) {
}
