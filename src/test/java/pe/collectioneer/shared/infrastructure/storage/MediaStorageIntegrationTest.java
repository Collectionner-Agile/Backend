package pe.collectioneer.shared.infrastructure.storage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;
import pe.collectioneer.shared.domain.MediaStoragePort;

import java.util.Base64;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Photos and avatars in object storage: stored by key, cleaned up with their rows, backfilled. */
@SpringBootTest(properties = "auctions.settlement.enabled=false")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class MediaStorageIntegrationTest {

    private static final String JPEG = "data:image/jpeg;base64,"
            + Base64.getEncoder().encodeToString(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x10, 0x20});

    /** A bucket in memory with the same contract as the Supabase one. */
    static class MemoryBucket implements MediaStoragePort {
        final Map<String, byte[]> objects = new ConcurrentHashMap<>();

        @Override public boolean remote() { return true; }
        @Override public StoredObject put(String key, String mimeType, byte[] content) {
            objects.put(key, content);
            return new StoredObject("https://cdn.test/" + key, key);
        }
        @Override public Optional<byte[]> load(String key) { return Optional.ofNullable(objects.get(key)); }
        @Override public void delete(Collection<String> keys) { keys.forEach(objects::remove); }
        @Override public Optional<String> keyOf(String url) {
            if (url == null || !url.startsWith("https://cdn.test/")) return Optional.empty();
            String key = url.substring("https://cdn.test/".length());
            return Optional.of(key.contains("?") ? key.substring(0, key.indexOf('?')) : key);
        }
    }

    @TestConfiguration
    static class Bucket {
        @Bean
        @Primary
        MemoryBucket memoryBucket() {
            return new MemoryBucket();
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private MemoryBucket bucket;
    @Autowired private JdbcTemplate jdbc;

    private String owner;

    @BeforeEach
    void setUp() throws Exception {
        owner = register("owner");
    }

    private String register(String username) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(username, username + "@collectioneer.pe", "Password123!", username);
        return json(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private JsonNode json(String body) throws Exception {
        return objectMapper.readTree(body);
    }

    private long piece() throws Exception {
        return json(mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Game Boy\",\"description\":\"x\",\"communityId\":1,\"value\":100,\"category\":\"Consolas\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    @Test
    @DisplayName("A photo goes to the bucket; the piece shows its URL; deleting the piece removes the file")
    void photoLifecycle() throws Exception {
        long piece = piece();
        JsonNode media = json(mockMvc.perform(post("/api/v1/media/upload")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mediaName\":\"front.jpg\",\"contentType\":\"image/jpeg\",\"attachedToId\":" + piece
                                + ",\"content\":\"" + JPEG + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

        String url = media.get("mediaURL").asText();
        assertThat(url).startsWith("https://cdn.test/collectibles/" + piece + "/").endsWith(".jpg");
        assertThat(bucket.objects).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT storage_key FROM media_assets", String.class))
                .isEqualTo(url.substring("https://cdn.test/".length()));
        assertThat(jdbc.queryForObject("SELECT primary_image_url FROM collectibles WHERE id = ?", String.class, piece))
                .isEqualTo(url);

        mockMvc.perform(delete("/api/v1/collectibles/" + piece).header(HttpHeaders.AUTHORIZATION, "Bearer " + owner))
                .andExpect(status().isNoContent());
        assertThat(bucket.objects).isEmpty();
    }

    @Test
    @DisplayName("Avatars: one object per user, versioned URL, bad types refused, removed with the account")
    void avatar() throws Exception {
        String avatarUrl = json(mockMvc.perform(put("/api/v1/users/me/avatar")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contentType\":\"image/jpeg\",\"content\":\"" + JPEG + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("avatarUrl").asText();
        assertThat(avatarUrl).matches("https://cdn\\.test/avatars/\\d+/avatar\\?v=\\d+");

        mockMvc.perform(put("/api/v1/users/me/avatar")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contentType\":\"image/svg+xml\",\"content\":\"PHN2Zy8+\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_MEDIA_TYPE"));

        mockMvc.perform(delete("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Password123!\"}"))
                .andExpect(status().isNoContent());
        assertThat(bucket.objects).isEmpty();
    }

    @Test
    @DisplayName("The backfill moves inline photos, main images and avatars, keeping rows consistent")
    void backfill() throws Exception {
        long piece = piece();
        Long userId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'owner'", Long.class);
        jdbc.update("INSERT INTO media_assets (collectible_id, uploader_id, media_name, media_url, content_type, created_at) "
                + "VALUES (?, ?, 'old.jpg', ?, 'image/jpeg', CURRENT_TIMESTAMP)", piece, userId, JPEG);
        jdbc.update("UPDATE collectibles SET primary_image_url = ? WHERE id = ?", JPEG, piece);
        jdbc.update("UPDATE users SET avatar_url = ? WHERE id = ?", JPEG, userId);
        jdbc.update("INSERT INTO media_assets (collectible_id, uploader_id, media_name, media_url, content_type, created_at) "
                + "VALUES (?, ?, 'bad.jpg', 'data:image/jpeg;base64,bm90IGFuIGltYWdl', 'image/jpeg', CURRENT_TIMESTAMP)", piece, userId);

        InlineMediaBackfill backfill = new InlineMediaBackfill(jdbc, bucket);
        InlineMediaBackfill.Run run = backfill.runOnce();

        assertThat(run.photos()).isEqualTo(1);
        assertThat(run.avatars()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT media_url FROM media_assets WHERE media_name = 'old.jpg'", String.class))
                .startsWith("https://cdn.test/collectibles/" + piece + "/");
        assertThat(jdbc.queryForObject("SELECT primary_image_url FROM collectibles WHERE id = ?", String.class, piece))
                .startsWith("https://cdn.test/");
        assertThat(jdbc.queryForObject("SELECT avatar_url FROM users WHERE id = ?", String.class, userId))
                .startsWith("https://cdn.test/avatars/" + userId + "/avatar");
        assertThat(jdbc.queryForObject("SELECT media_url FROM media_assets WHERE media_name = 'bad.jpg'", String.class))
                .as("invalid inline image left as it was").startsWith("data:");
        assertThat(backfill.runOnce()).isEqualTo(new InlineMediaBackfill.Run(0, 0, 0));
    }
}
