package pe.collectioneer.recognition.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.recognition.domain.repository.RecognitionUsagePort;
import pe.collectioneer.shared.domain.RateLimitExceededException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecognitionRateLimiterTest {

    /** Stands in for the shared table; two limiters over one store behave like two instances. */
    static final class InMemoryUsage implements RecognitionUsagePort {
        final Map<Long, long[]> rows = new LinkedHashMap<>(); // id -> {userId, epochMilli}
        long nextId = 1;

        @Override
        public synchronized long record(Long userId, Instant usedAt) {
            rows.put(nextId, new long[]{userId, usedAt.toEpochMilli()});
            return nextId++;
        }

        @Override
        public synchronized long countAfter(Long userId, Instant since) {
            return rows.values().stream().filter(r -> r[0] == userId && r[1] > since.toEpochMilli()).count();
        }

        @Override
        public synchronized Optional<Instant> oldestAfter(Long userId, Instant since) {
            return rows.values().stream().filter(r -> r[0] == userId && r[1] > since.toEpochMilli())
                    .map(r -> Instant.ofEpochMilli(r[1])).min(Instant::compareTo);
        }

        @Override
        public synchronized void delete(long usageId) {
            rows.remove(usageId);
        }

        @Override
        public synchronized int purgeUpTo(Instant cutoff) {
            int before = rows.size();
            rows.values().removeIf(r -> r[1] <= cutoff.toEpochMilli());
            return before - rows.size();
        }
    }

    private static final Instant T0 = Instant.parse("2026-11-25T10:00:00Z");

    private static RecognitionRateLimiter limiter(RecognitionUsagePort usage, Instant now) {
        return new RecognitionRateLimiter(usage, 2, Duration.ofMinutes(60), Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("The limit is shared: a second instance sees the first one's uses")
    void sharedAcrossInstances() {
        InMemoryUsage usage = new InMemoryUsage();
        limiter(usage, T0).acquire(1L);
        limiter(usage, T0).acquire(1L);
        assertThatThrownBy(() -> limiter(usage, T0).acquire(1L))
                .isInstanceOf(RateLimitExceededException.class);
        assertThat(usage.rows).hasSize(2);
    }

    @Test
    @DisplayName("A refused request leaves no row and reports when the oldest use leaves the window")
    void retryAfterFromOldestUse() {
        InMemoryUsage usage = new InMemoryUsage();
        limiter(usage, T0).acquire(1L);
        limiter(usage, T0.plusSeconds(600)).acquire(1L);
        RateLimitExceededException ex = (RateLimitExceededException) org.junit.jupiter.api.Assertions.assertThrows(
                RateLimitExceededException.class, () -> limiter(usage, T0.plusSeconds(1200)).acquire(1L));
        assertThat(ex.getRetryAfterSeconds()).isEqualTo(Duration.ofMinutes(40).toSeconds());
        assertThat(usage.rows).hasSize(2);
    }

    @Test
    @DisplayName("Uses older than the window stop counting; other users are independent")
    void windowSlidesPerUser() {
        InMemoryUsage usage = new InMemoryUsage();
        limiter(usage, T0).acquire(1L);
        limiter(usage, T0).acquire(1L);
        limiter(usage, T0).acquire(2L);
        limiter(usage, T0.plus(Duration.ofMinutes(61))).acquire(1L);
        assertThat(limiter(usage, T0.plus(Duration.ofMinutes(61))).purgeExpired()).isEqualTo(3);
    }

    @Test
    @DisplayName("Releasing a permit gives the slot back")
    void releaseGivesSlotBack() {
        InMemoryUsage usage = new InMemoryUsage();
        limiter(usage, T0).acquire(1L);
        RecognitionRateLimiter.Permit second = limiter(usage, T0).acquire(1L);
        limiter(usage, T0).release(second);
        limiter(usage, T0).acquire(1L);
        assertThat(usage.rows).hasSize(2);
    }
}
