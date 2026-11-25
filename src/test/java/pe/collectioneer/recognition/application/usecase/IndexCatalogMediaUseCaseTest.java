package pe.collectioneer.recognition.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.recognition.domain.model.EmbeddingCoverage;
import pe.collectioneer.recognition.domain.model.EmbeddingSpace;
import pe.collectioneer.recognition.domain.model.PendingEmbedding;
import pe.collectioneer.recognition.domain.model.StoredMedia;
import pe.collectioneer.recognition.domain.model.VisualNeighbour;
import pe.collectioneer.recognition.domain.repository.ImageEmbeddingPort;
import pe.collectioneer.recognition.domain.repository.MediaEmbeddingRepositoryPort;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class IndexCatalogMediaUseCaseTest {

    private static final String JPEG = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1});
    private static final String WEBP = "data:image/webp;base64," + Base64.getEncoder().encodeToString("RIFF0000WEBP".getBytes());

    /** In-memory queue that records what the use case did with each row. */
    static class FakeRepository implements MediaEmbeddingRepositoryPort {
        final Map<Long, StoredMedia> media = new HashMap<>();
        final List<PendingEmbedding> due = new ArrayList<>();
        final Map<Long, String> outcome = new HashMap<>();
        final Map<Long, Duration> retryDelay = new HashMap<>();
        int enqueued;

        @Override public boolean isAvailable() { return true; }
        @Override public int enqueueMissing(String model, int limit) { enqueued += limit; return 0; }
        @Override public List<PendingEmbedding> claim(String model, int limit, Duration lease) {
            List<PendingEmbedding> batch = List.copyOf(due.subList(0, Math.min(limit, due.size())));
            due.removeAll(batch);
            return batch;
        }
        @Override public Optional<StoredMedia> findMedia(long id) { return Optional.ofNullable(media.get(id)); }
        @Override public void complete(long id, float[] vector) { outcome.put(id, "done:" + vector.length); }
        @Override public void skip(long id, String reason) { outcome.put(id, "skipped:" + reason); }
        @Override public void retryAfter(long id, String error, Duration delay) { outcome.put(id, "retry:" + error); retryDelay.put(id, delay); }
        @Override public void fail(long id, String error) { outcome.put(id, "failed:" + error); }
        @Override public int retryFailed(String model) { return 0; }
        @Override public EmbeddingCoverage coverage(String model) { return null; }
        @Override public List<VisualNeighbour> nearest(String model, float[] vector, int limit) { return List.of(); }
    }

    static class FakeEmbedder implements ImageEmbeddingPort {
        RuntimeException error;
        int dimensions = EmbeddingSpace.DIMENSIONS;
        int calls;

        @Override public boolean isConfigured() { return true; }
        @Override public String modelName() { return "test-embed"; }
        @Override public String provider() { return "test"; }
        @Override public boolean supports(String mimeType) { return "image/jpeg".equals(mimeType); }
        @Override public float[] embed(byte[] image, String mimeType) {
            calls++;
            if (error != null) throw error;
            return new float[dimensions];
        }
    }

    private final FakeRepository repository = new FakeRepository();
    private final FakeEmbedder embedder = new FakeEmbedder();
    private final IndexCatalogMediaUseCase indexer = new IndexCatalogMediaUseCase(embedder, repository, 10, 3);

    @Test
    @DisplayName("Uploaded JPEGs get a vector; external URLs and unsupported types are skipped, not fetched")
    void embedsAndSkips() {
        repository.media.put(10L, new StoredMedia(JPEG, "image/jpeg"));
        repository.media.put(11L, new StoredMedia("https://example.com/a.jpg", "image/jpeg"));
        repository.media.put(12L, new StoredMedia(WEBP, "image/webp"));
        repository.due.addAll(List.of(new PendingEmbedding(1, 10, 1), new PendingEmbedding(2, 11, 1),
                new PendingEmbedding(3, 12, 1), new PendingEmbedding(4, 13, 1)));

        IndexCatalogMediaUseCase.Run run = indexer.runOnce();

        assertThat(run.claimed()).isEqualTo(4);
        assertThat(run.done()).isEqualTo(1);
        assertThat(run.skipped()).isEqualTo(3);
        assertThat(repository.outcome.get(1L)).isEqualTo("done:768");
        assertThat(repository.outcome.get(2L)).contains("not an uploaded image");
        assertThat(repository.outcome.get(3L)).contains("image/webp");
        assertThat(repository.outcome.get(4L)).contains("no longer exists");
        assertThat(embedder.calls).isEqualTo(1);
        assertThat(repository.enqueued).isEqualTo(100);
    }

    @Test
    @DisplayName("Provider errors back off exponentially and give up after the maximum attempts")
    void retriesThenFails() {
        repository.media.put(10L, new StoredMedia(JPEG, "image/jpeg"));
        embedder.error = new ServiceUnavailableException("down", "AI_EMBEDDINGS_RATE_LIMITED");
        repository.due.addAll(List.of(new PendingEmbedding(1, 10, 1), new PendingEmbedding(2, 10, 2),
                new PendingEmbedding(3, 10, 3)));

        IndexCatalogMediaUseCase.Run run = indexer.runOnce();

        assertThat(run.retrying()).isEqualTo(2);
        assertThat(run.failed()).isEqualTo(1);
        assertThat(repository.outcome.get(1L)).isEqualTo("retry:AI_EMBEDDINGS_RATE_LIMITED");
        assertThat(repository.retryDelay.get(1L)).isEqualTo(Duration.ofMinutes(2));
        assertThat(repository.retryDelay.get(2L)).isEqualTo(Duration.ofMinutes(4));
        assertThat(repository.outcome.get(3L)).isEqualTo("failed:AI_EMBEDDINGS_RATE_LIMITED");
        assertThat(IndexCatalogMediaUseCase.backoff(9)).isEqualTo(Duration.ofHours(1));
    }

    @Test
    @DisplayName("A vector of the wrong size is a configuration error: failed at once, no retries")
    void wrongDimensions() {
        repository.media.put(10L, new StoredMedia(JPEG, "image/jpeg"));
        embedder.dimensions = 512;
        repository.due.add(new PendingEmbedding(1, 10, 1));

        indexer.runOnce();

        assertThat(repository.outcome.get(1L)).isEqualTo("failed:model returned 512 dimensions, expected 768");
    }

    @Test
    @DisplayName("Without a provider nothing is queued or claimed")
    void idleWhenDisabled() {
        IndexCatalogMediaUseCase off = new IndexCatalogMediaUseCase(ImageEmbeddingPort.DISABLED, repository, 10, 3);
        repository.due.add(new PendingEmbedding(1, 10, 1));
        assertThat(off.runOnce()).isEqualTo(IndexCatalogMediaUseCase.Run.IDLE);
        assertThat(repository.due).hasSize(1);
        assertThat(off.coverage()).isEmpty();
    }
}
