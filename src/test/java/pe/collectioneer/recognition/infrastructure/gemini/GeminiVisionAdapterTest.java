package pe.collectioneer.recognition.infrastructure.gemini;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import pe.collectioneer.recognition.domain.model.VisualIdentification;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiVisionAdapterTest {

    private static final String URL = "https://gemini.test/v1beta/models/gemini-3.8-flash:generateContent";
    private static final byte[] IMAGE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3, 4, 5, 6, 7, 8, 9};

    private MockRestServiceServer server;
    private GeminiVisionAdapter adapter;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://gemini.test");
        server = MockRestServiceServer.bindTo(builder).build();
        adapter = new GeminiVisionAdapter(builder.build(), new ObjectMapper(), "test-key", "gemini-3.8-flash", 1);
    }

    private static String answer(String json) {
        String escaped = json.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "").replace("\n", "\\n");
        return """
                {"candidates":[{"content":{"parts":[{"text":"%s"}]},"finishReason":"STOP"}],"modelVersion":"gemini-3.8-flash-001"}
                """.formatted(escaped);
    }

    @Test
    @DisplayName("Sends the image inline with a JSON schema and the key only in a header")
    void parsesStructuredAnswer() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(jsonPath("$.contents[0].parts[0].inlineData.mimeType").value("image/jpeg"))
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andExpect(jsonPath("$.generationConfig.responseSchema.properties.catalog_category.enum[0]").value("Videojuegos Retro"))
                .andRespond(withSuccess(answer("""
                        {"image_usable":true,"detected":true,"is_collectible":true,"product_name":"Super Mario 64",
                         "category":"video game","catalog_category":"Videojuegos Retro","brand":"Nintendo","model":null,
                         "visible_text":["SUPER MARIO 64","NINTENDO 64"],"attributes":[{"name":"platform","value":"N64"}],
                         "confidence":0.87,"ambiguities":["region not visible"],"search_keywords":["mario","n64"]}
                        """), MediaType.APPLICATION_JSON));

        VisualIdentification result = adapter.identify(IMAGE, "image/jpeg", List.of("Videojuegos Retro"));

        assertThat(result.productName()).isEqualTo("Super Mario 64");
        assertThat(result.brand()).isEqualTo("Nintendo");
        assertThat(result.model()).isNull();
        assertThat(result.confidence()).isEqualTo(0.87);
        assertThat(result.attributes()).hasSize(1);
        assertThat(result.modelVersion()).isEqualTo("gemini-3.8-flash-001");
        server.verify();
    }

    @Test
    @DisplayName("Retries once on 429 and then succeeds")
    void retriesRateLimitedRequests() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo(URL)).andRespond(withSuccess(answer("""
                {"image_usable":true,"detected":false,"is_collectible":false,"confidence":0.1,
                 "visible_text":[],"attributes":[],"ambiguities":[],"search_keywords":[]}
                """), MediaType.APPLICATION_JSON));

        assertThat(adapter.identify(IMAGE, "image/jpeg", List.of()).detected()).isFalse();
        server.verify();
    }

    @Test
    @DisplayName("Persistent 5xx surfaces as AI_PROVIDER_BUSY after bounded retries")
    void failsAfterRetries() {
        server.expect(times(2), requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(() -> adapter.identify(IMAGE, "image/jpeg", List.of()))
                .isInstanceOf(ServiceUnavailableException.class)
                .extracting("errorCode").isEqualTo("AI_PROVIDER_BUSY");
    }

    @Test
    @DisplayName("Rejected credentials are not retried")
    void authErrors() {
        server.expect(times(1), requestTo(URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> adapter.identify(IMAGE, "image/jpeg", List.of()))
                .extracting("errorCode").isEqualTo("AI_PROVIDER_AUTH");
        server.verify();
    }

    @Test
    @DisplayName("Non-JSON answers are rejected instead of guessed")
    void invalidAnswer() {
        server.expect(requestTo(URL)).andRespond(withSuccess(answer("not json at all"), MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> adapter.identify(IMAGE, "image/jpeg", List.of()))
                .extracting("errorCode").isEqualTo("AI_INVALID_RESPONSE");
    }

    @Test
    @DisplayName("Safety-blocked answers become an unusable image result")
    void safetyBlock() {
        server.expect(requestTo(URL)).andRespond(withSuccess(
                "{\"candidates\":[{\"finishReason\":\"SAFETY\"}]}", MediaType.APPLICATION_JSON));
        VisualIdentification result = adapter.identify(IMAGE, "image/jpeg", List.of());
        assertThat(result.imageUsable()).isFalse();
        assertThat(result.detected()).isFalse();
    }

    @Test
    @DisplayName("Without a key the adapter reports not configured and makes no call")
    void notConfigured() {
        GeminiVisionAdapter unconfigured = new GeminiVisionAdapter(RestClient.create(), new ObjectMapper(), " ", "m", 1);
        assertThat(unconfigured.isConfigured()).isFalse();
        assertThatThrownBy(() -> unconfigured.identify(IMAGE, "image/jpeg", List.of()))
                .extracting("errorCode").isEqualTo("AI_NOT_CONFIGURED");
    }

    @Test
    @DisplayName("Prompt v2 can be requested per call, is recorded, and token usage is read")
    void promptVersionAndUsage() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.contents[0].parts[1].text").value(org.hamcrest.Matchers.containsString("possible reproduction:")))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[{"text":"{\\"image_usable\\":true,\\"detected\\":true,\\"is_collectible\\":true,\\"confidence\\":0.5,\\"visible_text\\":[],\\"attributes\\":[],\\"ambiguities\\":[],\\"search_keywords\\":[]}"}]},"finishReason":"STOP"}],
                         "usageMetadata":{"promptTokenCount":1290,"candidatesTokenCount":180,"thoughtsTokenCount":20}}
                        """, MediaType.APPLICATION_JSON));

        VisualIdentification result = adapter.identify(IMAGE, "image/jpeg", List.of(), "v2");

        assertThat(result.promptVersion()).isEqualTo("v2");
        assertThat(result.inputTokens()).isEqualTo(1290);
        assertThat(result.outputTokens()).isEqualTo(200);
        assertThat(adapter.promptVersion()).isEqualTo("v1");
        assertThat(adapter.promptVersions()).containsExactly("v1", "v2");
        server.verify();
    }

    @Test
    @DisplayName("v1 stays the default prompt; unknown versions are refused")
    void promptVersions() {
        assertThat(GeminiVisionAdapter.prompt(List.of())).doesNotContain("possible reproduction:");
        assertThat(GeminiVisionAdapter.promptV2(List.of("reloj"))).contains("set_number").contains("reloj");
        assertThatThrownBy(() -> adapter.identify(IMAGE, "image/jpeg", List.of(), "v9"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GeminiVisionAdapter(RestClient.builder().build(), new ObjectMapper(), "k", "m", 1, "v9"))
                .isInstanceOf(IllegalStateException.class);
    }
}
