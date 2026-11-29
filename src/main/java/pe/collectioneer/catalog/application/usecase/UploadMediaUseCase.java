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
import pe.collectioneer.shared.domain.UnauthorizedOperationException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import pe.collectioneer.shared.domain.ImageUpload;
import pe.collectioneer.shared.domain.MediaStoragePort;
import pe.collectioneer.shared.infrastructure.storage.AfterTransaction;

import java.util.List;
import java.util.UUID;

@Service
public class UploadMediaUseCase {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(UploadMediaUseCase.class);
    private static final int MAX_IMAGE_BYTES = 3 * 1024 * 1024;

    private final MediaAssetRepositoryPort mediaRepository;
    private final CollectibleRepositoryPort collectibleRepository;
    private final MediaStoragePort storage;

    public UploadMediaUseCase(
            MediaAssetRepositoryPort mediaRepository,
            CollectibleRepositoryPort collectibleRepository,
            MediaStoragePort storage) {
        this.mediaRepository = mediaRepository;
        this.collectibleRepository = collectibleRepository;
        this.storage = storage;
    }

    @Transactional
    public MediaAssetResponse execute(UploadMediaRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        CollectibleItem collectible = collectibleRepository.findByIdForUpdate(request.attachedToId())
                .orElseThrow(() -> new EntityNotFoundException("Coleccionable", request.attachedToId()));

        if (!collectible.getOwnerId().equals(currentUserId)) {
            throw new UnauthorizedOperationException("Solo el propietario puede adjuntar fotos a esta pieza.");
        }

        ImageUpload.Image image = ImageUpload.decode(request.contentType(), request.content(), MAX_IMAGE_BYTES);
        // Server-made key: the piece and a random id, nothing from the request.
        String key = "collectibles/" + collectible.getId() + "/" + UUID.randomUUID() + image.extension();
        MediaStoragePort.StoredObject stored = storage.put(key, image.mimeType(), image.bytes());
        if (stored.key() != null) {
            // The row below may still fail: then the uploaded file must not stay behind.
            AfterTransaction.onRollback(() -> deleteQuietly(stored.key()));
        }

        MediaAsset asset = MediaAsset.create(
                collectible.getId(),
                currentUserId,
                request.mediaName(),
                stored.url(),
                image.mimeType(),
                stored.key()
        );

        MediaAsset saved = mediaRepository.save(asset);

        collectible.addMediaAsset(saved);
        collectibleRepository.save(collectible);

        return MediaAssetResponse.fromDomain(saved);
    }

    private void deleteQuietly(String key) {
        try {
            storage.delete(List.of(key));
        } catch (RuntimeException ex) {
            log.warn("Could not remove an uploaded photo after a failed save: {}", ex.getClass().getSimpleName());
        }
    }
}
