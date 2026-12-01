package pe.collectioneer.recognition.domain.model;

/** One of the photos of a condition assessment; its type was read from its bytes. Never stored. */
public record ConditionPhoto(byte[] content, String mimeType) {
}
