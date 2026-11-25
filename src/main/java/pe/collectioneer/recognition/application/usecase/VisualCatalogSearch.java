package pe.collectioneer.recognition.application.usecase;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import pe.collectioneer.recognition.domain.model.VisualNeighbour;
import pe.collectioneer.recognition.domain.repository.ImageEmbeddingPort;
import pe.collectioneer.recognition.domain.repository.MediaEmbeddingRepositoryPort;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Nearest catalogue pieces by how the photo <em>looks</em> (plan phase 4.4): embed the user's
 * photo, then k-nearest-neighbour search over the catalogue photo vectors (pgvector).
 *
 * <p>It runs alongside the vision call, so in the usual case it adds no latency. It never fails
 * an analysis: when it is off, slow or broken the result says so and matching falls back to text
 * only, which is exactly the pre-phase-4 behaviour.
 */
@Service
public class VisualCatalogSearch {

    private static final Logger log = LoggerFactory.getLogger(VisualCatalogSearch.class);

    public enum Status { DISABLED, UNAVAILABLE, UNSUPPORTED_TYPE, USED, ERROR, TIMEOUT }

    /**
     * @param similarity collectible id → cosine similarity of its closest photo, best first;
     *                   empty unless {@code status} is USED
     */
    public record Result(Status status, String model, Map<Long, Double> similarity, Integer latencyMs, String error) {
        static Result of(Status status, String model) {
            return new Result(status, model, Map.of(), null, null);
        }

        public boolean used() {
            return status == Status.USED && !similarity.isEmpty();
        }
    }

    /** A search started before the vision call; {@link #await()} after it. */
    public final class Pending {
        private final CompletableFuture<Result> future;
        private final String model;

        private Pending(CompletableFuture<Result> future, String model) {
            this.future = future;
            this.model = model;
        }

        public Result await() {
            try {
                return future.get(awaitAfterVision.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException ex) {
                future.cancel(true);
                return Result.of(Status.TIMEOUT, model);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return Result.of(Status.TIMEOUT, model);
            } catch (ExecutionException | CancellationException ex) {
                return new Result(Status.ERROR, model, Map.of(), null, "INTERNAL");
            }
        }

        public void cancel() {
            future.cancel(true);
        }
    }

    private final ImageEmbeddingPort embedder;
    private final MediaEmbeddingRepositoryPort repository;
    private final int neighbours;
    private final Duration awaitAfterVision;
    private final ExecutorService executor;

    @Autowired
    public VisualCatalogSearch(
            ImageEmbeddingPort embedder,
            MediaEmbeddingRepositoryPort repository,
            @Value("${recognition.hybrid.neighbours:20}") int neighbours,
            @Value("${recognition.hybrid.await-ms:3000}") long awaitMs) {
        if (neighbours < 1 || neighbours > 30) {
            throw new IllegalStateException("recognition.hybrid.neighbours must be between 1 and 30");
        }
        this.embedder = embedder;
        this.repository = repository;
        this.neighbours = neighbours;
        this.awaitAfterVision = Duration.ofMillis(Math.max(0, awaitMs));
        // Virtual threads: each search mostly waits on HTTP and the database.
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
    }

    /** Off: unit tests and deployments without an embedding provider. */
    public static VisualCatalogSearch disabled() {
        return new VisualCatalogSearch(ImageEmbeddingPort.DISABLED, null, 20, 0);
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }

    public boolean isEnabled() {
        return embedder.isConfigured() && repository != null && repository.isAvailable();
    }

    public String modelName() {
        return embedder.modelName();
    }

    public String provider() {
        return embedder.provider();
    }

    public int neighbours() {
        return neighbours;
    }

    public Pending start(byte[] image, String mimeType) {
        String model = embedder.modelName();
        if (!embedder.isConfigured()) return done(Result.of(Status.DISABLED, model));
        if (repository == null || !repository.isAvailable()) return done(Result.of(Status.UNAVAILABLE, model));
        if (!embedder.supports(mimeType)) return done(Result.of(Status.UNSUPPORTED_TYPE, model));
        return new Pending(CompletableFuture.supplyAsync(() -> search(image, mimeType, model), executor), model);
    }

    /** Not searched on purpose (the blend gives the visual signal no weight). */
    public Pending off() {
        return done(Result.of(Status.DISABLED, embedder.modelName()));
    }

    private Pending done(Result result) {
        return new Pending(CompletableFuture.completedFuture(result), result.model());
    }

    private Result search(byte[] image, String mimeType, String model) {
        long started = System.nanoTime();
        try {
            float[] vector = embedder.embed(image, mimeType);
            // Several photos per piece: ask for more rows than pieces, keep each piece's best photo.
            List<VisualNeighbour> rows = repository.nearest(model, vector, Math.min(100, neighbours * 3));
            Map<Long, Double> best = new LinkedHashMap<>();
            for (VisualNeighbour row : rows) {
                if (best.size() >= neighbours && !best.containsKey(row.collectibleId())) continue;
                best.merge(row.collectibleId(), row.similarity(), Math::max);
            }
            int latencyMs = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - started) / 1_000_000);
            return new Result(Status.USED, model, Collections.unmodifiableMap(best), latencyMs, null);
        } catch (ServiceUnavailableException ex) {
            log.warn("Visual search skipped: {}", ex.getErrorCode());
            return new Result(Status.ERROR, model, Map.of(), null, ex.getErrorCode());
        } catch (RuntimeException ex) {
            log.warn("Visual search failed: {}", ex.getClass().getSimpleName());
            return new Result(Status.ERROR, model, Map.of(), null, ex.getClass().getSimpleName());
        }
    }
}
