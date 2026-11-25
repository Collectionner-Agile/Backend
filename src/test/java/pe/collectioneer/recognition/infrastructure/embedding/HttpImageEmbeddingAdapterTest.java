package pe.collectioneer.recognition.infrastructure.embedding;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class HttpImageEmbeddingAdapterTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 7};

    private MockRestServiceServer server;
    private HttpImageEmbeddingAdapter adapter;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://embeddings.test");
        server = MockRestServiceServer.bindTo(builder).build();
        adapter = new HttpImageEmbeddingAdapter(builder.build(), "http://embeddings.test", "secret", "siglip-base-768");
    }

    private static String answer(String model, int dimensions) {
        return "{\"model\":\"" + model + "\",\"vector\":[" + String.join(",", Collections.nCopies(dimensions, "0.25")) + "]}";
    }

    @Test
    @DisplayName("Posts the raw image with its type and the bearer token")
    void request() {
        server.expect(requestTo("http://embeddings.test/embed"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer secret"))
                .andExpect(header("Content-Type", "image/jpeg"))
                .andExpect(content().bytes(JPEG))
                .andRespond(withSuccess(answer("siglip-base-768", 768), MediaType.APPLICATION_JSON));

        assertThat(adapter.embed(JPEG, "image/jpeg")).hasSize(768).contains(0.25f);
        server.verify();
    }

    @Test
    @DisplayName("Refuses vectors from another model or of another size")
    void refusesMismatches() {
        server.expect(requestTo("http://embeddings.test/embed"))
                .andRespond(withSuccess(answer("clip-vit-b32", 768), MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> adapter.embed(JPEG, "image/jpeg"))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasFieldOrPropertyWithValue("errorCode", "AI_EMBEDDINGS_MODEL_MISMATCH");

        server.reset();
        server.expect(requestTo("http://embeddings.test/embed"))
                .andRespond(withSuccess(answer("siglip-base-768", 512), MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> adapter.embed(JPEG, "image/jpeg"))
                .hasFieldOrPropertyWithValue("errorCode", "AI_EMBEDDINGS_BAD_RESPONSE");
    }
}
