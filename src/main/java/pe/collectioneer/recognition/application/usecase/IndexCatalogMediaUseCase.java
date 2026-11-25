package pe.collectioneer.recognition.application.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import pe.collectioneer.recognition.domain.model.EmbeddingCoverage;
import pe.collectioneer.recognition.domain.model.EmbeddingSpace;
import pe.collectioneer.recognition.domain.model.PendingEmbedding;
import pe.collectioneer.recognition.domain.model.StoredMedia;
import pe.collectioneer.recognition.domain.repository.ImageEmbeddingPort;
import pe.collectioneer.recognition.domain.repository.MediaEmbeddingRepositoryPort;
import pe.collectioneer.recognition.domain.service.ImageDataUri;
import pe.collectioneer.shared.domain.MediaStoragePort;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Background indexing of catalogue photos (plan phase 4.3). Each run queues photos that have no
 * vector for the current model yet (new uploads and the existing catalogue alike), claims a
 * batch and embeds it. Failures are retried with exponential backoff and parked as 'failed'
 * after {@code maxAttempts}; an admin can send them back to the queue.
 *
 * <p>No transaction spans a provider call: rows are claimed with a lease, so two instances never
 * embed the same photo and a crashed run is picked up again when the lease ends.
 */
@Service
public class IndexCatalogMediaUseCase {

    private static final Logger log = LoggerFactory.getLogger(IndexCatalogMediaUseCase.class);
    static final Duration LEASE = Duration.ofMinutes(5);
    private static final long MAX_BACKOFF_MINUTES = 60;

    private final ImageEmbeddingPort embedder;
    private final MediaEmbeddingRepositoryPort repository;
    private final MediaStoragePort storage;
    private final int batchSize;
    private final int maxAttempts;

    public record Run(int queued, int claimed, int done, int skipped, int retrying, int failed) {
        public static final Run IDLE = new Run(0, 0, 0, 0, 0, 0);
    }

    public IndexCatalogMediaUseCase(
            ImageEmbeddingPort embedder,
            MediaEmbeddingRepositoryPort repository,
            @Value("${recognition.embeddings.indexer.batch-size:20}") int batchSize,
            @Value("${recognition.embeddings.indexer.max-attempts:5}") int maxAttempts) {
        this(embedder, repository, null, batchSize, maxAttempts);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public IndexCatalogMediaUseCase(
            ImageEmbeddingPort embedder,
            MediaEmbeddingRepositoryPort repository,
            MediaStoragePort storage,
            @Value("${recognition.embeddings.indexer.batch-size:20}") int batchSize,
            @Value("${recognition.embeddings.indexer.max-attempts:5}") int maxAttempts) {
        if (batchSize < 1 || maxAttempts < 1) {
            throw new IllegalStateException("recognition.embeddings.indexer batch-size and max-attempts must be positive");
        }
        this.embedder = embedder;
        this.repository = repository;
        this.storage = storage;
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
    }

    public boolean isEnabled() {
        return embedder.isConfigured() && repository.isAvailable();
    }

    public Run runOnce() {
        if (!isEnabled()) return Run.IDLE;
        String model = embedder.modelName();
        // Queue ahead of the batch so the backlog drains steadily; the unique key makes it idempotent.
        int queued = repository.enqueueMissing(model, batchSize * 10);
        List<PendingEmbedding> claimed = repository.claim(model, batchSize, LEASE);
        int done = 0, skipped = 0, retrying = 0, failed = 0;
        for (PendingEmbedding item : claimed) {
            switch (process(item)) {
                case DONE -> done++;
                case SKIPPED -> skipped++;
                case RETRYING -> retrying++;
                case FAILED -> failed++;
            }
        }
        Run run = new Run(queued, claimed.size(), done, skipped, retrying, failed);
        if (!claimed.isEmpty() || queued > 0) {
            log.info("Catalogue embeddings ({}): queued={} claimed={} done={} skipped={} retrying={} failed={}",
                    model, queued, claimed.size(), done, skipped, retrying, failed);
        }
        return run;
    }

    enum Outcome { DONE, SKIPPED, RETRYING, FAILED }

    Outcome process(PendingEmbedding item) {
        Optional<StoredMedia> media = repository.findMedia(item.mediaAssetId());
        if (media.isEmpty()) {
            repository.skip(item.id(), "photo no longer exists");
            return Outcome.SKIPPED;
        }
        Optional<ImageDataUri.Image> image;
        try {
            image = image(media.get());
        } catch (ServiceUnavailableException ex) {
            return retryOrFail(item, ex.getErrorCode());
        }
        if (image.isEmpty()) {
            repository.skip(item.id(), "not an uploaded image (only data: URIs and our own storage are read)");
            return Outcome.SKIPPED;
        }
        String mimeType = image.get().mimeType();
        if (!embedder.supports(mimeType)) {
            repository.skip(item.id(), "type " + mimeType + " not supported by " + embedder.modelName());
            return Outcome.SKIPPED;
        }
        float[] vector;
        try {
            vector = embedder.embed(image.get().bytes(), mimeType);
        } catch (ServiceUnavailableException ex) {
            return retryOrFail(item, ex.getErrorCode());
        } catch (RuntimeException ex) {
            return retryOrFail(item, ex.getClass().getSimpleName());
        }
        if (vector == null || vector.length != EmbeddingSpace.DIMENSIONS) {
            // A configuration problem, not a transient one: retrying returns the same size.
            repository.fail(item.id(), "model returned " + (vector == null ? 0 : vector.length)
                    + " dimensions, expected " + EmbeddingSpace.DIMENSIONS);
            return Outcome.FAILED;
        }
        repository.complete(item.id(), vector);
        return Outcome.DONE;
    }

    /** Inline photos are decoded; photos in our object storage are read by key, never by URL. */
    private Optional<ImageDataUri.Image> image(StoredMedia media) {
        if (media.storageKey() != null && storage != null && storage.remote()) {
            String type = media.contentType() == null ? "" : media.contentType();
            if (!type.startsWith("image/")) return Optional.empty();
            return storage.load(media.storageKey()).filter(bytes -> bytes.length > 0)
                    .map(bytes -> new ImageDataUri.Image(bytes, type));
        }
        return ImageDataUri.decode(media.url());
    }

    private Outcome retryOrFail(PendingEmbedding item, String error) {
        if (item.attempt() >= maxAttempts) {
            repository.fail(item.id(), error);
            return Outcome.FAILED;
        }
        repository.retryAfter(item.id(), error, backoff(item.attempt()));
        return Outcome.RETRYING;
    }

    /** 2, 4, 8, … minutes, at most an hour. */
    static Duration backoff(int attempt) {
        return Duration.ofMinutes(Math.min(MAX_BACKOFF_MINUTES, 1L << Math.min(attempt, 6)));
    }

    public Optional<EmbeddingCoverage> coverage() {
        if (!isEnabled()) return Optional.empty();
        return Optional.of(repository.coverage(embedder.modelName()));
    }

    public int retryFailed() {
        if (!isEnabled()) return 0;
        return repository.retryFailed(embedder.modelName());
    }

    public String provider() {
        return embedder.provider();
    }

    public String modelName() {
        return embedder.modelName();
    }

    public boolean storageAvailable() {
        return repository.isAvailable();
    }
}
