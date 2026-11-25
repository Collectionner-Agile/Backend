package pe.collectioneer.recognition.infrastructure.gemini;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import pe.collectioneer.recognition.domain.model.EmbeddingSpace;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.util.Base64;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiImageEmbeddingAdapterTest {

    private static final String URL = "https://gemini.test/v1beta/models/gemini-embedding-2:embedContent";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a};

    private MockRestServiceServer server;
    private GeminiImageEmbeddingAdapter adapter;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://gemini.test");
        server = MockRestServiceServer.bindTo(builder).build();
        adapter = new GeminiImageEmbeddingAdapter(builder.build(), "test-key", "gemini-embedding-2");
    }

    private static String values(int count, double value) {
        return String.join(",", Collections.nCopies(count, Double.toString(value)));
    }

    @Test
    @DisplayName("Sends the image inline with the stored dimension and the key as a header")
    void request() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(jsonPath("$.content.parts[0].inline_data.mime_type").value("image/png"))
                .andExpect(jsonPath("$.content.parts[0].inline_data.data").value(Base64.getEncoder().encodeToString(PNG)))
                .andExpect(jsonPath("$.output_dimensionality").value(EmbeddingSpace.DIMENSIONS))
                .andExpect(jsonPath("$.task_type").doesNotExist())
                .andRespond(withSuccess("{\"embedding\":{\"values\":[" + values(768, 0.5) + "]}}", MediaType.APPLICATION_JSON));

        float[] vector = adapter.embed(PNG, "image/png");

        assertThat(vector).hasSize(768);
        assertThat(vector[0]).isEqualTo(0.5f);
        server.verify();
    }

    @Test
    @DisplayName("Reads either documented response shape; a longer vector is cut and re-normalised")
    void responseShapes() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess("{\"embeddings\":[{\"values\":[" + values(3072, 1.0) + "]}]}", MediaType.APPLICATION_JSON));

        float[] vector = adapter.embed(PNG, "image/png");

        assertThat(vector).hasSize(768);
        double norm = 0;
        for (float v : vector) norm += v * v;
        assertThat(norm).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-4));
    }

    @Test
    @DisplayName("Short vectors, rate limits and unsupported types are clear errors")
    void errors() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess("{\"embedding\":{\"values\":[" + values(128, 0.1) + "]}}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> adapter.embed(PNG, "image/png"))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasFieldOrPropertyWithValue("errorCode", "AI_EMBEDDINGS_BAD_RESPONSE");

        server.reset();
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThatThrownBy(() -> adapter.embed(PNG, "image/png"))
                .hasFieldOrPropertyWithValue("errorCode", "AI_EMBEDDINGS_RATE_LIMITED");

        assertThat(adapter.supports("image/webp")).isFalse();
        assertThatThrownBy(() -> adapter.embed(PNG, "image/webp")).isInstanceOf(IllegalArgumentException.class);
        assertThat(new GeminiImageEmbeddingAdapter(RestClient.create(), "", "gemini-embedding-2").isConfigured()).isFalse();
    }
}
