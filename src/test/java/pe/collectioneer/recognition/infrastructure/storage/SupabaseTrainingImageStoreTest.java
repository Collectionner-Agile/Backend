package pe.collectioneer.recognition.infrastructure.storage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class SupabaseTrainingImageStoreTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3};
    private static final UUID ID = UUID.fromString("5b7f3c9e-1f7a-4c39-9a0e-2a7c3f1d0b11");

    private MockRestServiceServer server;
    private SupabaseTrainingImageStore store;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://project.supabase.test");
        server = MockRestServiceServer.bindTo(builder).build();
        store = new SupabaseTrainingImageStore(builder.build(), "service-key", "recognition-training");
    }

    @Test
    @DisplayName("Uploads to the private bucket under the analysis id, with the key only in headers")
    void uploads() {
        server.expect(requestTo("https://project.supabase.test/storage/v1/object/recognition-training/" + ID + ".jpg"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer service-key"))
                .andExpect(header("apikey", "service-key"))
                .andExpect(header("x-upsert", "true"))
                .andExpect(header("Content-Type", "image/jpeg"))
                .andExpect(content().bytes(JPEG))
                .andRespond(withSuccess());

        assertThat(store.put(ID, "image/jpeg", JPEG)).contains(ID + ".jpg");
        server.verify();
    }

    @Test
    @DisplayName("A storage error becomes TRAINING_STORAGE_UNAVAILABLE")
    void uploadFailure() {
        server.expect(requestTo("https://project.supabase.test/storage/v1/object/recognition-training/" + ID + ".png"))
                .andRespond(withServerError());
        assertThatThrownBy(() -> store.put(ID, "image/png", JPEG))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasFieldOrPropertyWithValue("errorCode", "TRAINING_STORAGE_UNAVAILABLE");
    }

    @Test
    @DisplayName("Deletes in batches with the prefixes body; nothing to delete sends nothing")
    void deletesInBatches() {
        List<String> keys = IntStream.range(0, 501).mapToObj(i -> "k" + i + ".jpg").toList();
        server.expect(times(2), requestTo("https://project.supabase.test/storage/v1/object/recognition-training"))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(jsonPath("$.prefixes").isArray())
                .andRespond(withSuccess());

        store.deleteAll(keys);
        store.deleteAll(List.of());
        server.verify();
    }

    @Test
    @DisplayName("A refused delete is reported, so callers keep the keys")
    void deleteFailure() {
        server.expect(requestTo("https://project.supabase.test/storage/v1/object/recognition-training"))
                .andRespond(withServerError());
        assertThatThrownBy(() -> store.deleteAll(List.of("a.jpg")))
                .isInstanceOf(ServiceUnavailableException.class);
    }
}
