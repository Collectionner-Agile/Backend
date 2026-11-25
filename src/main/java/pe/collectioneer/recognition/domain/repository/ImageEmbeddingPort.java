package pe.collectioneer.recognition.domain.repository;

/**
 * Turns an image into a vector of {@link pe.collectioneer.recognition.domain.model.EmbeddingSpace#DIMENSIONS}
 * numbers such that photos of the same object are close by cosine distance (plan phase 4).
 * Implementations: a managed multimodal model or a self-hosted one (ADR 0005).
 */
public interface ImageEmbeddingPort {

    boolean isConfigured();

    /** Stored with every vector; vectors of different models are never compared. */
    String modelName();

    /** "gemini", "http" or "none", for the admin config. */
    String provider();

    boolean supports(String mimeType);

    /**
     * @throws pe.collectioneer.shared.domain.ServiceUnavailableException when the provider fails
     *         or answers with something that is not a vector of the expected size
     */
    float[] embed(byte[] image, String mimeType);

    ImageEmbeddingPort DISABLED = new ImageEmbeddingPort() {
        @Override public boolean isConfigured() { return false; }
        @Override public String modelName() { return null; }
        @Override public String provider() { return "none"; }
        @Override public boolean supports(String mimeType) { return false; }
        @Override public float[] embed(byte[] image, String mimeType) {
            throw new IllegalStateException("image embeddings are not configured");
        }
    };
}
