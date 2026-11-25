package pe.collectioneer.recognition.domain.repository;

import java.time.Instant;
import java.util.Optional;

/**
 * Paid vision calls per user, kept in the shared database so that every backend instance sees the
 * same count. Each method commits on its own: a use recorded by one instance must be visible to
 * the next count of any other.
 */
public interface RecognitionUsagePort {

    /** Records one use and returns its id. */
    long record(Long userId, Instant usedAt);

    /** Uses of the user strictly after {@code since}. */
    long countAfter(Long userId, Instant since);

    /** The oldest use of the user strictly after {@code since}. */
    Optional<Instant> oldestAfter(Long userId, Instant since);

    void delete(long usageId);

    /** Removes uses at or before {@code cutoff}; returns how many. */
    int purgeUpTo(Instant cutoff);
}
