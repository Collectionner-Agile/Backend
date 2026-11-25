package pe.collectioneer.recognition.domain.repository;

import java.time.Instant;
import java.util.Optional;

/**
 * Results already paid for, by user and Idempotency-Key, in the shared database so a retry that
 * lands on another instance still gets the earlier answer. Holds serialized results, never images.
 */
public interface RecognitionIdempotencyPort {

    /** The stored result if it has not expired at {@code now}. */
    Optional<String> find(Long userId, String key, Instant now);

    /** Stores a result; a concurrent write of the same key keeps whichever lands first. */
    void save(Long userId, String key, String payload, Instant expiresAt);

    /** Removes results that expired at or before {@code now}; returns how many. */
    int purgeExpired(Instant now);
}
