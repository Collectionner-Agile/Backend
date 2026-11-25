package pe.collectioneer.recognition.application.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pe.collectioneer.recognition.domain.model.TrainingImage;
import pe.collectioneer.recognition.domain.model.TrainingImageRef;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.recognition.domain.repository.TrainingImageStore;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Scheduled clean-up for recognition data:
 * <ul>
 *   <li>hourly: usage outside the rate-limit window and expired idempotent results;</li>
 *   <li>daily: training photos older than the retention period (24 months by default), and,
 *       once object storage is configured, photos still kept inline in the database.</li>
 * </ul>
 * Each job is safe to miss or repeat.
 */
@Component
public class RecognitionHousekeeping {

    private static final Logger log = LoggerFactory.getLogger(RecognitionHousekeeping.class);
    private static final int BATCH = 200;
    /** Bounds one run so a large backlog cannot hold a scheduler thread for long. */
    private static final int MAX_BATCHES_PER_RUN = 50;

    private final RecognitionRateLimiter rateLimiter;
    private final RecognitionResultCache resultCache;
    private final RecognitionAnalysisRepositoryPort analyses;
    private final TrainingImageStore imageStore;
    private final Duration retention;
    private final Clock clock;

    public RecognitionHousekeeping(
            RecognitionRateLimiter rateLimiter,
            RecognitionResultCache resultCache,
            RecognitionAnalysisRepositoryPort analyses,
            TrainingImageStore imageStore,
            @Value("${recognition.training-retention-days:730}") long retentionDays) {
        this.rateLimiter = rateLimiter;
        this.resultCache = resultCache;
        this.analyses = analyses;
        this.imageStore = imageStore;
        this.retention = Duration.ofDays(retentionDays);
        this.clock = Clock.systemUTC();
    }

    @Scheduled(initialDelay = 120_000L, fixedDelay = 3_600_000L)
    public void purgeExpired() {
        try {
            int usage = rateLimiter.purgeExpired();
            int results = resultCache.purgeExpired();
            if (usage + results > 0) log.info("Recognition housekeeping removed {} usage rows and {} cached results", usage, results);
        } catch (RuntimeException ex) {
            log.warn("Recognition housekeeping failed: {}", ex.getClass().getSimpleName());
        }
    }

    @Scheduled(initialDelay = 300_000L, fixedDelay = 86_400_000L)
    public void maintainTrainingPhotos() {
        try {
            int expired = purgeExpiredPhotos();
            int moved = imageStore.remote() ? moveInlinePhotosToStorage() : 0;
            if (expired + moved > 0) log.info("Training photos: {} past retention deleted, {} moved to object storage", expired, moved);
        } catch (RuntimeException ex) {
            log.warn("Training photo maintenance failed: {}", ex.getClass().getSimpleName());
        }
    }

    int purgeExpiredPhotos() {
        Instant cutoff = clock.instant().minus(retention);
        int deleted = 0;
        for (int i = 0; i < MAX_BATCHES_PER_RUN; i++) {
            List<TrainingImageRef> batch = analyses.findTrainingImagesCreatedBefore(cutoff, BATCH);
            if (batch.isEmpty()) break;
            imageStore.deleteAll(batch.stream().map(TrainingImageRef::storageKey).filter(Objects::nonNull).toList());
            analyses.deleteTrainingImages(batch.stream().map(TrainingImageRef::analysisId).toList());
            deleted += batch.size();
            if (batch.size() < BATCH) break;
        }
        return deleted;
    }

    int moveInlinePhotosToStorage() {
        int moved = 0;
        for (int i = 0; i < MAX_BATCHES_PER_RUN; i++) {
            List<TrainingImage> batch = analyses.findInlineTrainingImages(10);
            if (batch.isEmpty()) break;
            for (TrainingImage image : batch) {
                imageStore.put(image.analysisId(), image.mimeType(), image.content())
                        .ifPresent(key -> analyses.moveTrainingImageToStorage(image.analysisId(), key));
                moved++;
            }
        }
        return moved;
    }
}
