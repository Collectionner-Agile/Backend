package pe.collectioneer.shared.infrastructure.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.ImageUpload;
import pe.collectioneer.shared.domain.MediaStoragePort;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Once object storage is on, moves images still stored inline (data: URIs) out of the database, a
 * batch at a time: catalogue photos, main images set directly on a piece, and avatars. Each row
 * is switched only if it still holds the same inline image (compare-and-set), so a concurrent edit
 * wins and the just-uploaded copy is removed. Inline images that fail validation are left as they
 * are and not retried until the next restart.
 */
@Component
@ConditionalOnProperty(name = "media.storage.provider", havingValue = "supabase")
public class InlineMediaBackfill {

    private static final Logger log = LoggerFactory.getLogger(InlineMediaBackfill.class);
    private static final Pattern DATA_URI = Pattern.compile("^data:(image/[a-z]+);base64,");
    static final int BATCH = 20;
    private static final int MAX_BYTES = 10 * 1024 * 1024;

    private final JdbcTemplate jdbc;
    private final MediaStoragePort storage;
    private final Set<String> invalid = ConcurrentHashMap.newKeySet();

    public InlineMediaBackfill(JdbcTemplate jdbc, MediaStoragePort storage) {
        this.jdbc = jdbc;
        this.storage = storage;
    }

    public record Run(int photos, int mainImages, int avatars) {
    }

    @Scheduled(initialDelayString = "${media.storage.backfill.initial-delay-ms:120000}",
            fixedDelayString = "${media.storage.backfill.poll-ms:300000}")
    public void scheduled() {
        try {
            Run run = runOnce();
            if (run.photos() + run.mainImages() + run.avatars() > 0) {
                log.info("Moved inline images to storage: photos={} mainImages={} avatars={}",
                        run.photos(), run.mainImages(), run.avatars());
            }
        } catch (RuntimeException ex) {
            log.warn("Inline image backfill failed: {}", ex.getClass().getSimpleName());
        }
    }

    public Run runOnce() {
        if (!storage.remote()) return new Run(0, 0, 0);
        return new Run(photos(), mainImages(), avatars());
    }

    private int photos() {
        int moved = 0;
        List<Object[]> rows = jdbc.query("SELECT id, collectible_id, media_url FROM media_assets "
                        + "WHERE storage_key IS NULL AND collectible_id IS NOT NULL AND media_url LIKE 'data:image/%' "
                        + "ORDER BY id LIMIT " + BATCH * 3,
                (rs, i) -> new Object[]{rs.getLong(1), rs.getLong(2), rs.getString(3)});
        for (Object[] row : rows) {
            if (moved >= BATCH) break;
            long id = (Long) row[0];
            long collectible = (Long) row[1];
            String inline = (String) row[2];
            ImageUpload.Image image = decode("media:" + id, inline);
            if (image == null) continue;
            MediaStoragePort.StoredObject stored = storage.put(
                    "collectibles/" + collectible + "/" + UUID.randomUUID() + image.extension(), image.mimeType(), image.bytes());
            int updated = jdbc.update("UPDATE media_assets SET media_url = ?, storage_key = ? WHERE id = ? AND storage_key IS NULL "
                    + "AND media_url = ?", stored.url(), stored.key(), id, inline);
            if (updated == 0) {
                storage.delete(List.of(stored.key()));
                continue;
            }
            // The piece's main image is usually its first photo, stored as the same data URI.
            jdbc.update("UPDATE collectibles SET primary_image_url = ? WHERE id = ? AND primary_image_url = ?",
                    stored.url(), collectible, inline);
            moved++;
        }
        return moved;
    }

    private int mainImages() {
        int moved = 0;
        List<Object[]> rows = jdbc.query("SELECT id, primary_image_url FROM collectibles "
                        + "WHERE primary_image_url LIKE 'data:image/%' ORDER BY id LIMIT " + BATCH * 3,
                (rs, i) -> new Object[]{rs.getLong(1), rs.getString(2)});
        for (Object[] row : rows) {
            if (moved >= BATCH) break;
            long id = (Long) row[0];
            String inline = (String) row[1];
            ImageUpload.Image image = decode("collectible:" + id, inline);
            if (image == null) continue;
            MediaStoragePort.StoredObject stored = storage.put(
                    "collectibles/" + id + "/main-" + UUID.randomUUID() + image.extension(), image.mimeType(), image.bytes());
            if (jdbc.update("UPDATE collectibles SET primary_image_url = ? WHERE id = ? AND primary_image_url = ?",
                    stored.url(), id, inline) == 0) {
                storage.delete(List.of(stored.key()));
                continue;
            }
            moved++;
        }
        return moved;
    }

    private int avatars() {
        int moved = 0;
        List<Object[]> rows = jdbc.query("SELECT id, avatar_url FROM users WHERE avatar_url LIKE 'data:image/%' "
                        + "ORDER BY id LIMIT " + BATCH * 3,
                (rs, i) -> new Object[]{rs.getLong(1), rs.getString(2)});
        for (Object[] row : rows) {
            if (moved >= BATCH) break;
            long id = (Long) row[0];
            String inline = (String) row[1];
            ImageUpload.Image image = decode("user:" + id, inline);
            if (image == null) continue;
            MediaStoragePort.StoredObject stored = storage.put("avatars/" + id + "/avatar", image.mimeType(), image.bytes());
            if (jdbc.update("UPDATE users SET avatar_url = ? WHERE id = ? AND avatar_url = ?",
                    stored.url() + "?v=" + System.currentTimeMillis(), id, inline) == 1) {
                moved++;
            }
        }
        return moved;
    }

    private ImageUpload.Image decode(String rowId, String inline) {
        if (invalid.contains(rowId)) return null;
        Matcher type = DATA_URI.matcher(inline);
        try {
            if (!type.find()) throw new BusinessRuleValidationException("not a base64 image", "INVALID_MEDIA_CONTENT");
            return ImageUpload.decode(type.group(1), inline, MAX_BYTES);
        } catch (BusinessRuleValidationException ex) {
            invalid.add(rowId);
            log.warn("Inline image {} left in place: {}", rowId, ex.getErrorCode());
            return null;
        }
    }
}
