package pe.collectioneer.recognition.application.usecase;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import pe.collectioneer.recognition.application.dto.RecognitionResponse;
import pe.collectioneer.recognition.domain.repository.RecognitionIdempotencyPort;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

/**
 * Short-lived idempotency store: a mobile retry with the same Idempotency-Key returns the earlier
 * result instead of paying for a second vision call, on whichever instance it lands. Holds results
 * only, never image bytes. A failure here never fails the analysis: the worst case is a second
 * paid call.
 */
@Component
public class RecognitionResultCache {

    static final Duration TTL = Duration.ofMinutes(10);
    private static final Logger log = LoggerFactory.getLogger(RecognitionResultCache.class);

    private final RecognitionIdempotencyPort store;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public RecognitionResultCache(RecognitionIdempotencyPort store, ObjectMapper objectMapper) {
        this(store, objectMapper, Clock.systemUTC());
    }

    RecognitionResultCache(RecognitionIdempotencyPort store, ObjectMapper objectMapper, Clock clock) {
        this.store = store;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public Optional<RecognitionResponse> get(Long userId, String key) {
        try {
            Optional<String> payload = store.find(userId, key, clock.instant());
            if (payload.isEmpty()) return Optional.empty();
            return Optional.of(objectMapper.readValue(payload.get(), RecognitionResponse.class));
        } catch (Exception ex) {
            log.warn("Idempotency lookup failed: {}", ex.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    public void put(Long userId, String key, RecognitionResponse response) {
        try {
            store.save(userId, key, objectMapper.writeValueAsString(response), clock.instant().plus(TTL));
        } catch (Exception ex) {
            log.warn("Could not store idempotent result: {}", ex.getClass().getSimpleName());
        }
    }

    public int purgeExpired() {
        return store.purgeExpired(clock.instant());
    }
}
