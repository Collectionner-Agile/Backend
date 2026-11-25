package pe.collectioneer.shared.infrastructure.storage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import pe.collectioneer.shared.domain.MediaStoragePort;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SupabaseMediaStorageTest {

    private static final String BASE = "https://ref.supabase.co";
    private MockRestServiceServer server;
    private SupabaseMediaStorage storage;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE);
        server = MockRestServiceServer.bindTo(builder).build();
        storage = new SupabaseMediaStorage(builder.build(), BASE + "/", "service-key", "catalog-media");
    }

    @Test
    @DisplayName("Uploads with the service key and hands back the public URL and the key")
    void put() {
        server.expect(requestTo(BASE + "/storage/v1/object/catalog-media/collectibles/7/a1.jpg"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer service-key"))
                .andExpect(header("x-upsert", "true"))
                .andExpect(header("Content-Type", "image/jpeg"))
                .andExpect(content().bytes(new byte[]{1, 2}))
                .andRespond(withSuccess());

        MediaStoragePort.StoredObject stored = storage.put("collectibles/7/a1.jpg", "image/jpeg", new byte[]{1, 2});

        assertThat(stored.url()).isEqualTo(BASE + "/storage/v1/object/public/catalog-media/collectibles/7/a1.jpg");
        assertThat(stored.key()).isEqualTo("collectibles/7/a1.jpg");
        server.verify();
    }

    @Test
    @DisplayName("Knows its own URLs (with or without a version query), and only those")
    void keyOf() {
        assertThat(storage.keyOf(BASE + "/storage/v1/object/public/catalog-media/avatars/3/avatar?v=12"))
                .contains("avatars/3/avatar");
        assertThat(storage.keyOf("https://evil.example/storage/v1/object/public/catalog-media/x.jpg")).isEmpty();
        assertThat(storage.keyOf(BASE + "/storage/v1/object/public/catalog-media/../secrets")).isEmpty();
        assertThat(storage.keyOf("data:image/png;base64,AAAA")).isEmpty();
        assertThat(storage.keyOf(null)).isEmpty();
    }

    @Test
    @DisplayName("Deletes in one call, reads missing objects as empty, refuses odd keys")
    void deleteLoadAndKeys() {
        server.expect(requestTo(BASE + "/storage/v1/object/catalog-media"))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(jsonPath("$.prefixes[0]").value("collectibles/7/a1.jpg"))
                .andRespond(withSuccess());
        server.expect(requestTo(BASE + "/storage/v1/object/catalog-media/collectibles/7/gone.jpg"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        storage.delete(List.of("collectibles/7/a1.jpg"));
        assertThat(storage.load("collectibles/7/gone.jpg")).isEmpty();
        server.verify();

        assertThatThrownBy(() -> storage.put("../etc/passwd", "image/jpeg", new byte[]{1}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SupabaseMediaStorage(RestClient.create(), BASE, "", "catalog-media"))
                .isInstanceOf(IllegalStateException.class);
    }
}
