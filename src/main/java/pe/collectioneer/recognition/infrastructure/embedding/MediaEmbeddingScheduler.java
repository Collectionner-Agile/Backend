package pe.collectioneer.recognition.infrastructure.embedding;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pe.collectioneer.recognition.application.usecase.IndexCatalogMediaUseCase;

/**
 * Drives catalogue photo indexing (plan phase 4.3). New uploads are picked up within one poll;
 * the first runs also backfill the existing catalogue. Does nothing while no embedding provider
 * is configured. Several instances can run it: claims are leased per row.
 */
@Component
@ConditionalOnProperty(name = "recognition.embeddings.indexer.enabled", havingValue = "true", matchIfMissing = true)
public class MediaEmbeddingScheduler {

    private static final Logger log = LoggerFactory.getLogger(MediaEmbeddingScheduler.class);

    private final IndexCatalogMediaUseCase indexer;

    public MediaEmbeddingScheduler(IndexCatalogMediaUseCase indexer) {
        this.indexer = indexer;
    }

    @Scheduled(initialDelayString = "${recognition.embeddings.indexer.initial-delay-ms:60000}",
            fixedDelayString = "${recognition.embeddings.indexer.poll-ms:30000}")
    public void run() {
        try {
            indexer.runOnce();
        } catch (RuntimeException ex) {
            // Never let one bad run stop the schedule; the rows stay queued for the next one.
            log.warn("Catalogue embedding run failed: {}", ex.getClass().getSimpleName());
        }
    }
}
