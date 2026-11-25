package pe.collectioneer.recognition.application.usecase;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pe.collectioneer.recognition.domain.repository.RecognitionUsagePort;
import pe.collectioneer.shared.domain.RateLimitExceededException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Per-user sliding-window limiter that caps paid vision calls. The uses live in the shared
 * database, so the limit holds across every backend instance.
 *
 * <p>Record first, then count: each use is committed before the count that judges it, so two
 * concurrent requests can never both see room for one. At the edge both may be refused, which is
 * the safe side for a paid call.
 */
@Component
public class RecognitionRateLimiter {

    private final RecognitionUsagePort usage;
    private final int maxRequests;
    private final Duration window;
    private final Clock clock;

    @Autowired
    public RecognitionRateLimiter(
            RecognitionUsagePort usage,
            @Value("${recognition.rate-limit.max-requests:10}") int maxRequests,
            @Value("${recognition.rate-limit.window-minutes:60}") long windowMinutes) {
        this(usage, maxRequests, Duration.ofMinutes(windowMinutes), Clock.systemUTC());
    }

    RecognitionRateLimiter(RecognitionUsagePort usage, int maxRequests, Duration window, Clock clock) {
        this.usage = usage;
        this.maxRequests = maxRequests;
        this.window = window;
        this.clock = clock;
    }

    public Permit acquire(Long userId) {
        Instant now = clock.instant();
        Instant windowStart = now.minus(window);
        long usageId = usage.record(userId, now);
        if (usage.countAfter(userId, windowStart) > maxRequests) {
            usage.delete(usageId);
            Instant oldest = usage.oldestAfter(userId, windowStart).orElse(now);
            long retryAfter = Math.max(1, Duration.between(now, oldest.plus(window)).toSeconds());
            throw new RateLimitExceededException(
                    "Alcanzaste el límite de análisis por ahora. Inténtalo más tarde.", retryAfter);
        }
        return new Permit(usageId);
    }

    /** Gives back a slot when the analysis failed before the vision provider was billed. */
    public void release(Permit permit) {
        if (permit != null) usage.delete(permit.usageId());
    }

    /** Uses older than the window no longer count and can go. */
    public int purgeExpired() {
        return usage.purgeUpTo(clock.instant().minus(window));
    }

    public record Permit(long usageId) {
    }
}
