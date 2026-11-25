package pe.collectioneer.recognition.infrastructure.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pe.collectioneer.recognition.domain.model.EmbeddingCoverage;
import pe.collectioneer.recognition.domain.model.EmbeddingSpace;
import pe.collectioneer.recognition.domain.model.PendingEmbedding;
import pe.collectioneer.recognition.domain.model.StoredMedia;
import pe.collectioneer.recognition.domain.model.VisualNeighbour;
import pe.collectioneer.recognition.domain.repository.MediaEmbeddingRepositoryPort;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * pgvector storage of catalogue photo embeddings (migration V13). Plain SQL: the vector type is
 * not something JPA maps, and the table is not an entity so Hibernate validation ignores it.
 *
 * <p>pgvector may live outside the search path (Supabase keeps extensions in "extensions"), so
 * the type and the distance operator are schema-qualified with the schema found at first use.
 */
@Component
public class MediaEmbeddingJdbcAdapter implements MediaEmbeddingRepositoryPort {

    private static final Logger log = LoggerFactory.getLogger(MediaEmbeddingJdbcAdapter.class);
    private static final int MAX_ERROR_LENGTH = 500;
    /** HNSW candidate list per query; must be at least the number of rows asked for. */
    private static final int EF_SEARCH = 100;

    /** A missing pgvector is re-checked after this long (e.g. the database was briefly unreachable). */
    private static final long RECHECK_NANOS = Duration.ofMinutes(5).toNanos();

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private volatile Optional<String> vectorSchema;
    private volatile long checkedAt;

    public MediaEmbeddingJdbcAdapter(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public boolean isAvailable() {
        return schema().isPresent();
    }

    private Optional<String> schema() {
        Optional<String> known = vectorSchema;
        if (known != null && (known.isPresent() || System.nanoTime() - checkedAt < RECHECK_NANOS)) return known;
        synchronized (this) {
            known = vectorSchema;
            if (known == null || (known.isEmpty() && System.nanoTime() - checkedAt >= RECHECK_NANOS)) {
                known = detectSchema();
                checkedAt = System.nanoTime();
                vectorSchema = known;
            }
            return known;
        }
    }

    private Optional<String> detectSchema() {
        try {
            List<String> schemas = jdbc.queryForList(
                    "SELECT n.nspname FROM pg_extension e JOIN pg_namespace n ON n.oid = e.extnamespace "
                            + "WHERE e.extname = 'vector'", String.class);
            Boolean table = jdbc.queryForObject("SELECT to_regclass('media_embeddings') IS NOT NULL", Boolean.class);
            if (schemas.isEmpty() || !Boolean.TRUE.equals(table)) {
                log.warn("Visual search unavailable: pgvector or media_embeddings missing (migration V13)");
                return Optional.empty();
            }
            String schema = schemas.get(0);
            if (!schema.matches("[a-z_][a-z0-9_]*")) {
                log.warn("Visual search unavailable: unexpected pgvector schema name");
                return Optional.empty();
            }
            return Optional.of(schema);
        } catch (DataAccessException ex) {
            // Not PostgreSQL (H2 in tests) or no access to the catalog.
            log.info("Visual search unavailable on this database");
            return Optional.empty();
        }
    }

    private String vectorType() {
        return schema().orElseThrow(() -> new IllegalStateException("pgvector unavailable")) + ".vector";
    }

    private String cosineDistance() {
        return "OPERATOR(" + schema().orElseThrow(() -> new IllegalStateException("pgvector unavailable")) + ".<=>)";
    }

    @Override
    public int enqueueMissing(String model, int limit) {
        return jdbc.update("""
                INSERT INTO media_embeddings (media_asset_id, collectible_id, model, status)
                SELECT m.id, m.collectible_id, ?, 'pending'
                FROM media_assets m
                WHERE m.collectible_id IS NOT NULL
                  AND NOT EXISTS (SELECT 1 FROM media_embeddings e WHERE e.media_asset_id = m.id AND e.model = ?)
                ORDER BY m.id
                LIMIT ?
                ON CONFLICT (media_asset_id, model) DO NOTHING
                """, model, model, limit);
    }

    @Override
    public List<PendingEmbedding> claim(String model, int limit, Duration lease) {
        return jdbc.query("""
                UPDATE media_embeddings e
                SET attempts = e.attempts + 1,
                    next_attempt_at = CURRENT_TIMESTAMP + make_interval(secs => ?),
                    updated_at = CURRENT_TIMESTAMP
                WHERE e.id IN (
                    SELECT id FROM media_embeddings
                    WHERE model = ? AND status = 'pending' AND next_attempt_at <= CURRENT_TIMESTAMP
                    ORDER BY next_attempt_at, id
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED)
                RETURNING e.id, e.media_asset_id, e.attempts
                """,
                (rs, i) -> new PendingEmbedding(rs.getLong(1), rs.getLong(2), rs.getInt(3)),
                (double) lease.toSeconds(), model, limit);
    }

    @Override
    public Optional<StoredMedia> findMedia(long mediaAssetId) {
        return jdbc.query("SELECT media_url, content_type, storage_key FROM media_assets WHERE id = ?",
                        (rs, i) -> new StoredMedia(rs.getString(1), rs.getString(2), rs.getString(3)), mediaAssetId)
                .stream().findFirst();
    }

    @Override
    public void complete(long id, float[] vector) {
        jdbc.update("UPDATE media_embeddings SET status = 'done', embedding = CAST(? AS " + vectorType() + "), "
                + "last_error = NULL, updated_at = CURRENT_TIMESTAMP WHERE id = ?", literal(vector), id);
    }

    @Override
    public void skip(long id, String reason) {
        jdbc.update("UPDATE media_embeddings SET status = 'skipped', last_error = ?, updated_at = CURRENT_TIMESTAMP "
                + "WHERE id = ?", truncate(reason), id);
    }

    @Override
    public void retryAfter(long id, String error, Duration delay) {
        jdbc.update("UPDATE media_embeddings SET last_error = ?, "
                        + "next_attempt_at = CURRENT_TIMESTAMP + make_interval(secs => ?), updated_at = CURRENT_TIMESTAMP "
                        + "WHERE id = ? AND status = 'pending'",
                truncate(error), (double) delay.toSeconds(), id);
    }

    @Override
    public void fail(long id, String error) {
        jdbc.update("UPDATE media_embeddings SET status = 'failed', last_error = ?, updated_at = CURRENT_TIMESTAMP "
                + "WHERE id = ?", truncate(error), id);
    }

    @Override
    public int retryFailed(String model) {
        return jdbc.update("UPDATE media_embeddings SET status = 'pending', attempts = 0, last_error = NULL, "
                + "next_attempt_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP "
                + "WHERE model = ? AND status = 'failed'", model);
    }

    @Override
    public EmbeddingCoverage coverage(String model) {
        Long photos = jdbc.queryForObject("SELECT count(*) FROM media_assets WHERE collectible_id IS NOT NULL", Long.class);
        Map<String, Long> byStatus = new java.util.HashMap<>();
        jdbc.query("SELECT status, count(*) FROM media_embeddings WHERE model = ? GROUP BY status",
                rs -> { byStatus.put(rs.getString(1), rs.getLong(2)); }, model);
        Set<String> errors = new LinkedHashSet<>();
        jdbc.query("SELECT last_error FROM media_embeddings WHERE model = ? AND last_error IS NOT NULL "
                        + "ORDER BY updated_at DESC LIMIT 50",
                rs -> { if (errors.size() < 5) errors.add(rs.getString(1)); }, model);
        long queued = byStatus.values().stream().mapToLong(Long::longValue).sum();
        return new EmbeddingCoverage(model, photos == null ? 0 : photos, queued,
                byStatus.getOrDefault("done", 0L), byStatus.getOrDefault("pending", 0L),
                byStatus.getOrDefault("failed", 0L), byStatus.getOrDefault("skipped", 0L),
                List.copyOf(errors));
    }

    @Override
    public List<VisualNeighbour> nearest(String model, float[] vector, int limit) {
        if (limit > EF_SEARCH) throw new IllegalArgumentException("at most " + EF_SEARCH + " neighbours");
        String query = literal(vector);
        String distance = "embedding " + cosineDistance() + " CAST(? AS " + vectorType() + ")";
        return transactions.execute(status -> {
            // Only for this transaction: a wider candidate list than the default 40.
            jdbc.execute("SET LOCAL hnsw.ef_search = " + EF_SEARCH);
            List<VisualNeighbour> rows = new ArrayList<>();
            jdbc.query("SELECT collectible_id, media_asset_id, 1 - (" + distance + ") FROM media_embeddings "
                            + "WHERE model = ? AND status = 'done' ORDER BY " + distance + " LIMIT ?",
                    rs -> { rows.add(new VisualNeighbour(rs.getLong(1), rs.getLong(2), rs.getDouble(3))); },
                    query, model, query, limit);
            return rows;
        });
    }

    /** pgvector text form: [0.1,0.2,...]. Validated so nothing but numbers reaches the cast. */
    static String literal(float[] vector) {
        if (vector == null || vector.length != EmbeddingSpace.DIMENSIONS) {
            throw new IllegalArgumentException("expected " + EmbeddingSpace.DIMENSIONS + " dimensions");
        }
        StringBuilder text = new StringBuilder(vector.length * 12).append('[');
        for (int i = 0; i < vector.length; i++) {
            if (!Float.isFinite(vector[i])) throw new IllegalArgumentException("vector has a non-finite value");
            if (i > 0) text.append(',');
            text.append(vector[i]);
        }
        return text.append(']').toString();
    }

    private static String truncate(String value) {
        if (value == null) return null;
        return value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }
}
