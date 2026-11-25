package pe.collectioneer.recognition.infrastructure.storage;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import pe.collectioneer.recognition.domain.repository.TrainingImageStore;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/** Default for local development and tests: photos stay in the database row. */
@Component
@ConditionalOnProperty(name = "recognition.training-storage.provider", havingValue = "database", matchIfMissing = true)
public class DatabaseTrainingImageStore implements TrainingImageStore {

    @Override
    public boolean remote() {
        return false;
    }

    @Override
    public Optional<String> put(UUID analysisId, String mimeType, byte[] content) {
        return Optional.empty();
    }

    @Override
    public Optional<byte[]> load(String storageKey) {
        return Optional.empty();
    }

    @Override
    public void deleteAll(Collection<String> storageKeys) {
        // Nothing outside the database; deleting the rows deletes the photos.
    }
}
