package pe.collectioneer.recognition.application.usecase;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pe.collectioneer.shared.domain.RateLimitExceededException;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-user sliding-window limiter that caps paid vision calls. In-memory by design: the backend
 * runs as a single instance; a shared store is needed before scaling horizontally.
 */
@Component
public class RecognitionRateLimiter {

    private final int maxRequests;
    private final Duration window;
    private final Clock clock;
    private final Map<Long, Deque<Long>> requests = new ConcurrentHashMap<>();

    @Autowired
    public RecognitionRateLimiter(
            @Value("${recognition.rate-limit.max-requests:10}") int maxRequests,
            @Value("${recognition.rate-limit.window-minutes:60}") long windowMinutes) {
        this(maxRequests, Duration.ofMinutes(windowMinutes), Clock.systemUTC());
    }

    RecognitionRateLimiter(int maxRequests, Duration window, Clock clock) {
        this.maxRequests = maxRequests;
        this.window = window;
        this.clock = clock;
    }

    public void acquire(Long userId) {
        long now = clock.millis();
        Deque<Long> timestamps = requests.computeIfAbsent(userId, id -> new ArrayDeque<>());
        synchronized (timestamps) {
            long windowStart = now - window.toMillis();
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= windowStart) timestamps.pollFirst();
            if (timestamps.size() >= maxRequests) {
                long retryAfter = Math.max(1, (timestamps.peekFirst() + window.toMillis() - now) / 1000);
                throw new RateLimitExceededException(
                        "Alcanzaste el límite de análisis por ahora. Inténtalo más tarde.", retryAfter);
            }
            timestamps.addLast(now);
        }
    }

    /** Gives back a slot when the analysis failed before the vision provider was billed. */
    public void release(Long userId) {
        Deque<Long> timestamps = requests.get(userId);
        if (timestamps == null) return;
        synchronized (timestamps) {
            timestamps.pollLast();
        }
    }
}
