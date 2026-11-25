package pe.collectioneer.identity.application.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.application.dto.AvatarUploadRequest;
import pe.collectioneer.identity.application.dto.UserResponse;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.domain.ImageUpload;
import pe.collectioneer.shared.domain.MediaStoragePort;
import pe.collectioneer.shared.domain.UserAccountDeletionRequested;
import pe.collectioneer.shared.infrastructure.storage.AfterTransaction;

import java.time.Clock;
import java.util.List;

/**
 * Profile picture upload. One object per user ({@code avatars/<id>/avatar}), overwritten on each
 * upload; the URL carries a version so clients and CDNs do not keep showing the old picture. The
 * object is removed when the account is deleted.
 */
@Service
public class UploadAvatarUseCase {

    private static final Logger log = LoggerFactory.getLogger(UploadAvatarUseCase.class);
    static final int MAX_AVATAR_BYTES = 2 * 1024 * 1024;

    private final UserRepositoryPort userRepository;
    private final MediaStoragePort storage;
    private final Clock clock = Clock.systemUTC();

    public UploadAvatarUseCase(UserRepositoryPort userRepository, MediaStoragePort storage) {
        this.userRepository = userRepository;
        this.storage = storage;
    }

    static String key(Long userId) {
        return "avatars/" + userId + "/avatar";
    }

    @Transactional
    public UserResponse execute(Long userId, AvatarUploadRequest request) {
        UserAccount user = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("Usuario", userId));
        ImageUpload.Image image = ImageUpload.decode(request.contentType(), request.content(), MAX_AVATAR_BYTES);
        MediaStoragePort.StoredObject stored = storage.put(key(userId), image.mimeType(), image.bytes());
        String url = stored.key() == null ? stored.url() : stored.url() + "?v=" + clock.millis();
        user.changeAvatar(url);
        return UserResponse.fromDomain(userRepository.save(user));
    }

    /** The picture goes with the account, once its deletion is committed. */
    @EventListener
    public void onAccountDeletion(UserAccountDeletionRequested event) {
        if (!storage.remote()) return;
        String key = key(event.userId());
        AfterTransaction.onCommit(() -> {
            try {
                storage.delete(List.of(key));
            } catch (RuntimeException ex) {
                log.warn("Avatar of deleted account left in storage: {}", ex.getClass().getSimpleName());
            }
        });
    }
}
