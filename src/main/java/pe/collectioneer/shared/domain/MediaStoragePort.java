package pe.collectioneer.shared.domain;

import java.util.Collection;
import java.util.Optional;

/**
 * Where public images (catalogue photos, avatars) live. {@code database} (default, local/tests)
 * keeps them inline as {@code data:} URIs, as before; {@code supabase} uploads them to a public
 * Storage bucket and returns its URL, so the database holds only the address.
 */
public interface MediaStoragePort {

    /**
     * @param url what clients load: a public https URL, or a data: URI with the inline provider
     * @param key object key to load or delete it later; null with the inline provider
     */
    record StoredObject(String url, String key) {
    }

    /** True when images go to object storage (keys are meaningful). */
    boolean remote();

    /** Stores {@code content} under {@code key}, replacing what was there. */
    StoredObject put(String key, String mimeType, byte[] content);

    /** The object's bytes, or empty when it does not exist (or the provider is inline). */
    Optional<byte[]> load(String key);

    /** Deletes these objects; missing ones are ignored. */
    void delete(Collection<String> keys);

    /** The object key behind one of this storage's public URLs; empty for any other address. */
    default Optional<String> keyOf(String url) {
        return Optional.empty();
    }
}
