package pe.collectioneer.recognition.domain.service;

import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

/**
 * Catalogue photos uploaded through the API are stored as {@code data:<type>;base64,<bytes>}
 * (catalog UploadMediaUseCase). Anything else (an external URL) is not fetched: indexing it would
 * mean downloading arbitrary addresses from the server.
 */
public final class ImageDataUri {

    public record Image(byte[] bytes, String mimeType) {
    }

    private ImageDataUri() {
    }

    public static Optional<Image> decode(String url) {
        if (url == null || !url.startsWith("data:")) return Optional.empty();
        int comma = url.indexOf(',');
        if (comma < 0) return Optional.empty();
        String header = url.substring(5, comma).toLowerCase(Locale.ROOT);
        if (!header.endsWith(";base64")) return Optional.empty();
        String mimeType = header.substring(0, header.length() - ";base64".length()).trim();
        if (!mimeType.startsWith("image/")) return Optional.empty();
        try {
            byte[] bytes = Base64.getDecoder().decode(url.substring(comma + 1));
            return bytes.length == 0 ? Optional.empty() : Optional.of(new Image(bytes, mimeType));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
