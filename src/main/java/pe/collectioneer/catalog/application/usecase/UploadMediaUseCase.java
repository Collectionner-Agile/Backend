package pe.collectioneer.catalog.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.application.dto.MediaAssetResponse;
import pe.collectioneer.catalog.application.dto.UploadMediaRequest;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.model.MediaAsset;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.catalog.domain.repository.MediaAssetRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.util.Base64;
import java.util.Set;

@Service
public class UploadMediaUseCase {

    private static final int MAX_IMAGE_BYTES = 3 * 1024 * 1024;
    private static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    private final MediaAssetRepositoryPort mediaRepository;
    private final CollectibleRepositoryPort collectibleRepository;

    public UploadMediaUseCase(
            MediaAssetRepositoryPort mediaRepository,
            CollectibleRepositoryPort collectibleRepository) {
        this.mediaRepository = mediaRepository;
        this.collectibleRepository = collectibleRepository;
    }

    @Transactional
    public MediaAssetResponse execute(UploadMediaRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        CollectibleItem collectible = collectibleRepository.findById(request.attachedToId())
                .orElseThrow(() -> new EntityNotFoundException("Coleccionable", request.attachedToId()));

        if (!collectible.getOwnerId().equals(currentUserId)) {
            throw new UnauthorizedOperationException("Solo el propietario puede adjuntar fotos a esta pieza.");
        }

        String contentType = request.contentType().trim().toLowerCase(java.util.Locale.ROOT);
        if (!ALLOWED_TYPES.contains(contentType)) {
            throw new BusinessRuleValidationException("Solo se permiten imágenes JPEG, PNG o WebP.", "UNSUPPORTED_MEDIA_TYPE");
        }

        String base64 = request.content();
        if (base64.startsWith("data:")) {
            String prefix = "data:" + contentType + ";base64,";
            if (!base64.startsWith(prefix)) {
                throw new BusinessRuleValidationException("El tipo de imagen y el contenido no coinciden.", "INVALID_MEDIA_CONTENT");
            }
            base64 = base64.substring(prefix.length());
        }
        if (base64.length() > ((MAX_IMAGE_BYTES + 2) / 3) * 4 + 4) {
            throw new BusinessRuleValidationException("La imagen supera el límite de 3 MB.", "MEDIA_TOO_LARGE");
        }

        byte[] image;
        try {
            image = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleValidationException("La imagen Base64 no es válida.", "INVALID_MEDIA_CONTENT");
        }
        if (image.length == 0 || image.length > MAX_IMAGE_BYTES || !matchesSignature(contentType, image)) {
            throw new BusinessRuleValidationException("El contenido no corresponde a una imagen admitida de hasta 3 MB.", "INVALID_MEDIA_CONTENT");
        }
        String mediaUrl = "data:" + contentType + ";base64," + Base64.getEncoder().encodeToString(image);

        MediaAsset asset = MediaAsset.create(
                collectible.getId(),
                currentUserId,
                request.mediaName(),
                mediaUrl,
                contentType
        );

        MediaAsset saved = mediaRepository.save(asset);

        collectible.addMediaAsset(saved);
        collectibleRepository.save(collectible);

        return MediaAssetResponse.fromDomain(saved);
    }

    private static boolean matchesSignature(String contentType, byte[] bytes) {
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
