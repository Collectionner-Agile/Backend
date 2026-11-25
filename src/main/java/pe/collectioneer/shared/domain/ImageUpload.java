package pe.collectioneer.shared.domain;

import java.util.Base64;
import java.util.Locale;
import java.util.Set;

/**
 * Validation of an uploaded image sent as base64 (optionally as a data: URI): JPEG, PNG or WebP,
 * at most {@code maxBytes}, and the bytes must start like the declared type. Shared by catalogue
 * photos and avatars so both reject the same things with the same error codes.
 */
public final class ImageUpload {

    public static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    public record Image(byte[] bytes, String mimeType) {
        public String dataUri() {
            return "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(bytes);
        }

        public String extension() {
            return ImageUpload.extension(mimeType);
        }
    }

    private ImageUpload() {
    }

    public static Image decode(String declaredType, String content, int maxBytes) {
        String contentType = declaredType == null ? "" : declaredType.trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_TYPES.contains(contentType)) {
            throw new BusinessRuleValidationException("Solo se permiten imágenes JPEG, PNG o WebP.", "UNSUPPORTED_MEDIA_TYPE");
        }
        String base64 = content == null ? "" : content;
        if (base64.startsWith("data:")) {
            String prefix = "data:" + contentType + ";base64,";
            if (!base64.startsWith(prefix)) {
                throw new BusinessRuleValidationException("El tipo de imagen y el contenido no coinciden.", "INVALID_MEDIA_CONTENT");
            }
            base64 = base64.substring(prefix.length());
        }
        if (base64.length() > ((maxBytes + 2) / 3) * 4 + 4) {
            throw new BusinessRuleValidationException(
                    "La imagen supera el límite de " + (maxBytes / (1024 * 1024)) + " MB.", "MEDIA_TOO_LARGE");
        }
        byte[] image;
        try {
            image = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleValidationException("La imagen Base64 no es válida.", "INVALID_MEDIA_CONTENT");
        }
        if (image.length == 0 || image.length > maxBytes || !matchesSignature(contentType, image)) {
            throw new BusinessRuleValidationException(
                    "El contenido no corresponde a una imagen admitida de hasta " + (maxBytes / (1024 * 1024)) + " MB.",
                    "INVALID_MEDIA_CONTENT");
        }
        return new Image(image, contentType);
    }

    public static String extension(String mimeType) {
        return switch (mimeType) {
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };
    }

    static boolean matchesSignature(String contentType, byte[] bytes) {
        return switch (contentType) {
            case "image/jpeg" -> bytes.length >= 3 && (bytes[0] & 0xff) == 0xff
                    && (bytes[1] & 0xff) == 0xd8 && (bytes[2] & 0xff) == 0xff;
            case "image/png" -> bytes.length >= 8 && (bytes[0] & 0xff) == 0x89
                    && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                    && (bytes[4] & 0xff) == 0x0d && (bytes[5] & 0xff) == 0x0a
                    && (bytes[6] & 0xff) == 0x1a && (bytes[7] & 0xff) == 0x0a;
            case "image/webp" -> bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I'
                    && bytes[2] == 'F' && bytes[3] == 'F' && bytes[8] == 'W'
                    && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
            default -> false;
        };
    }
}
