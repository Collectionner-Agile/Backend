package pe.collectioneer.recognition.domain.repository;

import pe.collectioneer.recognition.domain.model.VisualIdentification;

import java.util.List;

public interface VisionModelPort {

    boolean isConfigured();

    String modelName();

    /**
     * @param catalogCategories categories the catalogue currently uses, so the model can map
     *                          its answer onto them instead of inventing new ones
     */
    VisualIdentification identify(byte[] image, String mimeType, List<String> catalogCategories);

    /** Prompt version used by {@link #identify}; recorded with every analysis. */
    default String promptVersion() {
        return null;
    }

    /** Prompt versions this adapter can run, for evaluation; the first is the default. */
    default List<String> promptVersions() {
        return List.of();
    }

    /**
     * Same as {@link #identify} with another prompt version. Used only by administrators to
     * compare prompts on the golden set before switching the default.
     */
    default VisualIdentification identify(byte[] image, String mimeType, List<String> catalogCategories, String promptVersion) {
        return identify(image, mimeType, catalogCategories);
    }
}
