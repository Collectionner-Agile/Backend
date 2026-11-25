package pe.collectioneer.recognition.domain.model;

/** Where a catalogue photo lives (media_assets.media_url) and its declared type. */
public record StoredMedia(String url, String contentType) {
}
