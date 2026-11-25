package pe.collectioneer.recognition.infrastructure.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import pe.collectioneer.recognition.domain.model.EmbeddingCoverage;
import pe.collectioneer.recognition.domain.model.EmbeddingSpace;
import pe.collectioneer.recognition.domain.model.PendingEmbedding;
import pe.collectioneer.recognition.domain.model.VisualNeighbour;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migration V13 and the pgvector adapter against a real PostgreSQL 16 with pgvector. Like on
 * Supabase, the extension is installed in an "extensions" schema outside the search path, which
 * is what the schema-qualified SQL has to cope with. Skipped when Docker is not available.
 */
@Testcontainers(disabledWithoutDocker = true)
class MediaEmbeddingPostgresTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"))
            // Fail instead of hanging if a statement ever waits on a lock.
            .withUrlParam("socketTimeout", "120");

    private static DriverManagerDataSource dataSource;
    private static JdbcTemplate jdbc;
    private MediaEmbeddingJdbcAdapter adapter;

    @BeforeAll
    static void migrate() {
        dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        jdbc = new JdbcTemplate(dataSource);
        // Supabase-like setup: the roles V5 names and an extensions schema.
        jdbc.execute("CREATE ROLE postgres NOLOGIN");
        jdbc.execute("CREATE ROLE anon NOLOGIN");
        jdbc.execute("CREATE ROLE authenticated NOLOGIN");
        jdbc.execute("CREATE SCHEMA extensions");
        // V5 alters every public table, the history table included: lock with an advisory lock
        // instead of a row lock on that table, or Flyway would wait on itself.
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                .configuration(java.util.Map.of("flyway.postgresql.transactional.lock", "false"))
                .load().migrate();
        jdbc.update("INSERT INTO users (id, username, email, password_hash, name) VALUES (1, 'owner', 'o@x.pe', 'x', 'Owner')");
        for (long id = 1; id <= 3; id++) {
            jdbc.update("INSERT INTO collectibles (id, owner_id, name, description, estimated_value) VALUES (?, 1, ?, '', 10)",
                    id, "piece " + id);
        }
    }

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM media_embeddings");
        jdbc.update("DELETE FROM media_assets");
        adapter = new MediaEmbeddingJdbcAdapter(jdbc, new DataSourceTransactionManager(dataSource));
    }

    private static void media(long id, long collectible, String url) {
        jdbc.update("INSERT INTO media_assets (id, collectible_id, uploader_id, media_name, media_url, content_type) "
                + "VALUES (?, ?, 1, 'p', ?, 'image/jpeg')", id, collectible, url);
    }

    /** A unit vector pointing mostly along {@code axis}, slightly towards {@code tilt}. */
    private static float[] vector(int axis, int tilt, float amount) {
        float[] v = new float[EmbeddingSpace.DIMENSIONS];
        v[axis] = 1;
        v[tilt] = amount;
        return v;
    }

    @Test
    @DisplayName("V13 installs pgvector outside the search path and the adapter still finds it")
    void schema() {
        assertThat(jdbc.queryForObject("SELECT n.nspname FROM pg_extension e JOIN pg_namespace n ON n.oid = e.extnamespace "
                + "WHERE e.extname = 'vector'", String.class)).isEqualTo("extensions");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_indexes WHERE indexname = 'idx_media_embeddings_hnsw'", Long.class))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT relrowsecurity FROM pg_class WHERE relname = 'media_embeddings'", Boolean.class))
                .isTrue();
        assertThat(adapter.isAvailable()).isTrue();
    }

    @Test
    @DisplayName("Queue: enqueue once per photo and model, claim with a lease, complete, retry, fail")
    void queue() {
        media(10, 1, "data:image/jpeg;base64,AA==");
        media(11, 2, "data:image/jpeg;base64,AA==");

        assertThat(adapter.enqueueMissing("m1", 100)).isEqualTo(2);
        assertThat(adapter.enqueueMissing("m1", 100)).isZero();
        assertThat(adapter.enqueueMissing("m2", 1)).isEqualTo(1);

        List<PendingEmbedding> claimed = adapter.claim("m1", 10, Duration.ofMinutes(5));
        assertThat(claimed).extracting(PendingEmbedding::mediaAssetId).containsExactlyInAnyOrder(10L, 11L);
        assertThat(claimed).allMatch(p -> p.attempt() == 1);
        assertThat(adapter.claim("m1", 10, Duration.ofMinutes(5))).as("leased rows are hidden").isEmpty();

        PendingEmbedding first = claimed.get(0);
        PendingEmbedding second = claimed.get(1);
        adapter.complete(first.id(), vector(0, 1, 0.1f));
        adapter.retryAfter(second.id(), "AI_EMBEDDINGS_TIMEOUT", Duration.ZERO);
        List<PendingEmbedding> again = adapter.claim("m1", 10, Duration.ofMinutes(5));
        assertThat(again).singleElement().satisfies(p -> {
            assertThat(p.id()).isEqualTo(second.id());
            assertThat(p.attempt()).isEqualTo(2);
        });
        adapter.fail(second.id(), "AI_EMBEDDINGS_TIMEOUT");

        EmbeddingCoverage coverage = adapter.coverage("m1");
        assertThat(coverage.photos()).isEqualTo(2);
        assertThat(coverage.done()).isEqualTo(1);
        assertThat(coverage.failed()).isEqualTo(1);
        assertThat(coverage.ratio()).isEqualTo(0.5);
        assertThat(coverage.recentErrors()).containsExactly("AI_EMBEDDINGS_TIMEOUT");

        assertThat(adapter.retryFailed("m1")).isEqualTo(1);
        assertThat(adapter.claim("m1", 10, Duration.ofMinutes(5))).singleElement()
                .satisfies(p -> assertThat(p.attempt()).isEqualTo(1));
        assertThat(adapter.findMedia(10)).get().satisfies(m -> assertThat(m.url()).startsWith("data:image/jpeg"));
    }

    @Test
    @DisplayName("Nearest photos by cosine similarity, only of the asked model and only with a vector")
    void nearest() {
        media(20, 1, "data:a");
        media(21, 2, "data:b");
        media(22, 3, "data:c");
        adapter.enqueueMissing("m1", 100);
        adapter.enqueueMissing("other", 100);
        for (PendingEmbedding p : adapter.claim("m1", 10, Duration.ofMinutes(5))) {
            if (p.mediaAssetId() == 20) adapter.complete(p.id(), vector(0, 1, 0.2f));
            if (p.mediaAssetId() == 21) adapter.complete(p.id(), vector(1, 0, 0.2f));
            // 22 stays without a vector
        }
        for (PendingEmbedding p : adapter.claim("other", 10, Duration.ofMinutes(5))) {
            adapter.complete(p.id(), vector(0, 1, 0f));
        }

        List<VisualNeighbour> rows = adapter.nearest("m1", vector(0, 1, 0f), 10);

        assertThat(rows).extracting(VisualNeighbour::collectibleId).containsExactly(1L, 2L);
        assertThat(rows.get(0).similarity()).isGreaterThan(0.95);
        assertThat(rows.get(1).similarity()).isLessThan(0.3);
    }

    @Test
    @DisplayName("Deleting a photo or a piece removes its vectors")
    void cascades() {
        media(30, 1, "data:a");
        adapter.enqueueMissing("m1", 100);
        jdbc.update("DELETE FROM media_assets WHERE id = 30");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM media_embeddings", Long.class)).isZero();
    }
}
