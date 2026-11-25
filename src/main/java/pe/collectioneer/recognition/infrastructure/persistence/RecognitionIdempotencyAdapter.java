package pe.collectioneer.recognition.infrastructure.persistence;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.recognition.domain.repository.RecognitionIdempotencyPort;

import java.time.Instant;
import java.util.Optional;

@Component
public class RecognitionIdempotencyAdapter implements RecognitionIdempotencyPort {

    private final SpringDataRecognitionIdempotencyRepository entries;

    public RecognitionIdempotencyAdapter(SpringDataRecognitionIdempotencyRepository entries) {
        this.entries = entries;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<String> find(Long userId, String key, Instant now) {
        return entries.findById(cacheKey(userId, key))
                .filter(entry -> entry.getExpiresAt().isAfter(now))
                .map(RecognitionIdempotencyJpaEntity::getResponse);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void save(Long userId, String key, String payload, Instant expiresAt) {
        String id = cacheKey(userId, key);
        // An expired row with the same key is replaced; a live one is kept (first result wins).
        entries.findById(id).ifPresentOrElse(
                existing -> {
                    if (!existing.getExpiresAt().isAfter(Instant.now())) {
                        entries.save(new RecognitionIdempotencyJpaEntity(id, userId, payload, expiresAt));
                    }
                },
                () -> entries.save(new RecognitionIdempotencyJpaEntity(id, userId, payload, expiresAt)));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int purgeExpired(Instant now) {
        return entries.deleteExpired(now);
    }

    private static String cacheKey(Long userId, String key) {
        return userId + ":" + key;
    }
}
