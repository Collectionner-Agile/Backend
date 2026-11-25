package pe.collectioneer.recognition.domain.model;

/**
 * Where a catalogue photo lives: its URL (media_assets.media_url), declared type and, when it is
 * in object storage (V15), the object key to read it from.
 */
public record StoredMedia(String url, String contentType, String storageKey) {
    public StoredMedia(String url, String contentType) {
        this(url, contentType, null);
    }
}
