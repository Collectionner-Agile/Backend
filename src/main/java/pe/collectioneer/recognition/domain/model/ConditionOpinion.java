package pe.collectioneer.recognition.domain.model;

import pe.collectioneer.shared.domain.PriceEstimate;

/**
 * What the model answered, not yet trusted.
 *
 * @param score        the score exactly as the model gave it; null when it could not judge the photos
 * @param observations what it saw, or null
 * @param price        its rough price range, or null when it gave no usable one
 */
public record ConditionOpinion(String score, String observations, String modelVersion, PriceEstimate price) {

    public ConditionOpinion(String score, String observations, String modelVersion) {
        this(score, observations, modelVersion, null);
    }
}
