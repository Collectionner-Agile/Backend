package pe.collectioneer.shared.infrastructure.storage;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import pe.collectioneer.shared.domain.MediaStoragePort;

import java.util.Base64;
import java.util.Collection;
import java.util.Optional;

/**
 * Images kept inline as data: URIs in the database: the behaviour before object storage, still
 * the default for local development and tests. Nothing is stored anywhere else.
 */
@Component
@ConditionalOnProperty(name = "media.storage.provider", havingValue = "database", matchIfMissing = true)
public class InlineMediaStorage implements MediaStoragePort {

    @Override
    public boolean remote() {
        return false;
    }

    @Override
    public StoredObject put(String key, String mimeType, byte[] content) {
        return new StoredObject("data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(content), null);
    }

    @Override
    public Optional<byte[]> load(String key) {
        return Optional.empty();
    }

    @Override
    public void delete(Collection<String> keys) {
        // Inline images go away with their rows.
    }
}
