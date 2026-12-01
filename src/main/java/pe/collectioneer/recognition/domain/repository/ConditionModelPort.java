package pe.collectioneer.recognition.domain.repository;

import pe.collectioneer.recognition.domain.model.ConditionOpinion;
import pe.collectioneer.recognition.domain.model.ConditionPhoto;

import java.util.List;
import java.util.Locale;

/** The vision model asked how well kept a piece looks in a set of photos (HU11). */
public interface ConditionModelPort {

    boolean isConfigured();

    String modelName();

    /**
     * @param language the app's language, for the observations a person reads
     * @throws pe.collectioneer.shared.domain.ServiceUnavailableException when the provider gives no usable answer
     */
    ConditionOpinion assess(List<ConditionPhoto> photos, Locale language);
}
