package pe.collectioneer.recognition.domain.repository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * Where consented training photos are kept. With object storage the database row holds only the
 * key; without it (local development, tests) the bytes stay in the row.
 */
public interface TrainingImageStore {

    /** True when photos go to object storage rather than the database row. */
    boolean remote();

    /**
     * Stores the photo and returns its key, or empty when the bytes should stay in the database
     * row. Throws {@code ServiceUnavailableException} when the storage refuses it.
     */
    Optional<String> put(UUID analysisId, String mimeType, byte[] content);

    /** Reads a stored photo for curation; empty if it no longer exists. */
    Optional<byte[]> load(String storageKey);

    /**
     * Deletes the objects. Throws {@code ServiceUnavailableException} when the storage refuses it,
     * so callers can stop before forgetting keys whose photos still exist.
     */
    void deleteAll(Collection<String> storageKeys);
}
