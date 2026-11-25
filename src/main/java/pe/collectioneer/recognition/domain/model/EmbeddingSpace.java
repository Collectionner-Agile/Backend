package pe.collectioneer.recognition.domain.model;

/**
 * Shape of the vectors stored in media_embeddings (migration V13: {@code vector(768)}). Every
 * provider must return exactly this many dimensions; changing it needs a new migration and a
 * full re-index (ADR 0005).
 */
public final class EmbeddingSpace {

    public static final int DIMENSIONS = 768;

    private EmbeddingSpace() {
    }
}
