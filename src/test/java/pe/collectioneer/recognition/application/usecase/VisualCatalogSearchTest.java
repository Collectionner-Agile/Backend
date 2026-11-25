package pe.collectioneer.recognition.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.recognition.domain.model.EmbeddingSpace;
import pe.collectioneer.recognition.domain.model.VisualNeighbour;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VisualCatalogSearchTest {

    private static final byte[] PHOTO = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    static final class Repository extends IndexCatalogMediaUseCaseTest.FakeRepository {
        final List<VisualNeighbour> rows = new ArrayList<>();
        boolean available = true;
        int asked;

        @Override public boolean isAvailable() { return available; }
        @Override public List<VisualNeighbour> nearest(String model, float[] vector, int limit) {
            asked = limit;
            assertThat(vector).hasSize(EmbeddingSpace.DIMENSIONS);
            return rows.stream().limit(limit).toList();
        }
    }

    private final Repository repository = new Repository();
    private final IndexCatalogMediaUseCaseTest.FakeEmbedder embedder = new IndexCatalogMediaUseCaseTest.FakeEmbedder();

    @Test
    @DisplayName("Keeps each piece's closest photo, closest pieces first, at most N pieces")
    void aggregatesByPiece() {
        repository.rows.addAll(List.of(
                new VisualNeighbour(7, 70, 0.93), new VisualNeighbour(8, 80, 0.90),
                new VisualNeighbour(7, 71, 0.88), new VisualNeighbour(9, 90, 0.70)));
        VisualCatalogSearch search = new VisualCatalogSearch(embedder, repository, 2, 2000);

        VisualCatalogSearch.Result result = search.start(PHOTO, "image/jpeg").await();

        assertThat(result.status()).isEqualTo(VisualCatalogSearch.Status.USED);
        assertThat(result.used()).isTrue();
        assertThat(result.similarity()).containsExactly(java.util.Map.entry(7L, 0.93), java.util.Map.entry(8L, 0.90));
        assertThat(result.model()).isEqualTo("test-embed");
        assertThat(result.latencyMs()).isNotNull();
        assertThat(repository.asked).isEqualTo(6);
    }

    @Test
    @DisplayName("Off, unavailable, unsupported or failing: a status, never an exception")
    void degradesQuietly() {
        assertThat(VisualCatalogSearch.disabled().start(PHOTO, "image/jpeg").await().status())
                .isEqualTo(VisualCatalogSearch.Status.DISABLED);

        VisualCatalogSearch search = new VisualCatalogSearch(embedder, repository, 20, 2000);
        assertThat(search.start(PHOTO, "image/webp").await().status()).isEqualTo(VisualCatalogSearch.Status.UNSUPPORTED_TYPE);

        embedder.error = new ServiceUnavailableException("down", "AI_EMBEDDINGS_TIMEOUT");
        VisualCatalogSearch.Result failed = search.start(PHOTO, "image/jpeg").await();
        assertThat(failed.status()).isEqualTo(VisualCatalogSearch.Status.ERROR);
        assertThat(failed.error()).isEqualTo("AI_EMBEDDINGS_TIMEOUT");
        assertThat(failed.used()).isFalse();

        repository.available = false;
        assertThat(search.start(PHOTO, "image/jpeg").await().status()).isEqualTo(VisualCatalogSearch.Status.UNAVAILABLE);
    }

    @Test
    @DisplayName("A search slower than the allowed wait is dropped")
    void timesOut() {
        IndexCatalogMediaUseCaseTest.FakeEmbedder slow = new IndexCatalogMediaUseCaseTest.FakeEmbedder() {
            @Override public float[] embed(byte[] image, String mimeType) {
                try {
                    Thread.sleep(Duration.ofSeconds(2));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                return super.embed(image, mimeType);
            }
        };
        VisualCatalogSearch search = new VisualCatalogSearch(slow, repository, 20, 50);
        assertThat(search.start(PHOTO, "image/jpeg").await().status()).isEqualTo(VisualCatalogSearch.Status.TIMEOUT);
    }
}
