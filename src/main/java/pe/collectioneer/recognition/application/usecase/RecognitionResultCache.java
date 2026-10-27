package pe.collectioneer.recognition.application.usecase;

import org.springframework.stereotype.Component;
import pe.collectioneer.recognition.application.dto.RecognitionResponse;

import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Short-lived idempotency store: a mobile retry with the same Idempotency-Key returns the earlier
 * result instead of paying for a second vision call. Holds results only, never image bytes.
 */
@Component
public class RecognitionResultCache {

    private static final int MAX_ENTRIES = 512;
    private static final Duration TTL = Duration.ofMinutes(10);

    private final Clock clock;
    private final Map<String, Entry> entries = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Entry> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    public RecognitionResultCache() {
        this(Clock.systemUTC());
    }

    RecognitionResultCache(Clock clock) {
        this.clock = clock;
    }

    public synchronized Optional<RecognitionResponse> get(Long userId, String key) {
        Entry entry = entries.get(cacheKey(userId, key));
        if (entry == null) return Optional.empty();
        if (entry.expiresAt() < clock.millis()) {
            entries.remove(cacheKey(userId, key));
            return Optional.empty();
        }
        return Optional.of(entry.response());
    }

    public synchronized void put(Long userId, String key, RecognitionResponse response) {
        entries.put(cacheKey(userId, key), new Entry(response, clock.millis() + TTL.toMillis()));
    }

    private static String cacheKey(Long userId, String key) {
        return userId + ":" + key;
    }

    private record Entry(RecognitionResponse response, long expiresAt) {
    }
}
