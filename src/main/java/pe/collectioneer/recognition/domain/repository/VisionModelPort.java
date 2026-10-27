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
}
