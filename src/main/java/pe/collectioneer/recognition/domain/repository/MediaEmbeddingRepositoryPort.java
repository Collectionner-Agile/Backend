package pe.collectioneer.recognition.domain.repository;

import pe.collectioneer.recognition.domain.model.EmbeddingCoverage;
import pe.collectioneer.recognition.domain.model.PendingEmbedding;
import pe.collectioneer.recognition.domain.model.StoredMedia;
import pe.collectioneer.recognition.domain.model.VisualNeighbour;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Vectors of catalogue photos (table media_embeddings, pgvector) and the work queue that fills
 * it. One row per photo and model, so switching models re-indexes without touching old vectors.
 */
public interface MediaEmbeddingRepositoryPort {

    /** False when the database has no pgvector or no media_embeddings table (H2 in tests). */
    boolean isAvailable();

    /** Queues up to {@code limit} catalogue photos that have no row for {@code model}; returns how many. */
    int enqueueMissing(String model, int limit);

    /**
     * Takes up to {@code limit} due rows of {@code model}, counts the attempt and hides them for
     * {@code lease} so another instance does not take them meanwhile.
     */
    List<PendingEmbedding> claim(String model, int limit, Duration lease);

    Optional<StoredMedia> findMedia(long mediaAssetId);

    void complete(long id, float[] vector);

    void skip(long id, String reason);

    /** Back to the queue after {@code delay}, measured on the database clock like the lease. */
    void retryAfter(long id, String error, Duration delay);

    void fail(long id, String error);

    /** Moves failed rows of {@code model} back to the queue; returns how many. */
    int retryFailed(String model);

    EmbeddingCoverage coverage(String model);

    /** Closest indexed photos of {@code model} to {@code vector}, closest first. */
    List<VisualNeighbour> nearest(String model, float[] vector, int limit);
}
