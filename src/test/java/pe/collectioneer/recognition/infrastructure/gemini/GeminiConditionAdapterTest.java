package pe.collectioneer.recognition.infrastructure.gemini;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import pe.collectioneer.recognition.domain.model.ConditionOpinion;
import pe.collectioneer.recognition.domain.model.ConditionPhoto;
import pe.collectioneer.shared.domain.PriceEstimate;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** HU11: what is sent to Gemini and how its answer is read. The HTTP layer is faked. */
class GeminiConditionAdapterTest {

    private static final String URL = "https://gemini.test/v1beta/models/gemini-3.8-flash:generateContent";
    private static final Locale SPANISH = Locale.forLanguageTag("es");
    private static final List<ConditionPhoto> PHOTOS = IntStream.range(0, 5)
            .mapToObj(i -> new ConditionPhoto(new byte[]{1, 2, (byte) i}, i == 4 ? "image/png" : "image/jpeg"))
            .toList();

    private MockRestServiceServer server;
    private GeminiConditionAdapter adapter;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://gemini.test");
        server = MockRestServiceServer.bindTo(builder).build();
        adapter = new GeminiConditionAdapter(builder.build(), new ObjectMapper(), "test-key", "gemini-3.8-flash", 1);
    }

    private static String answer(String json) {
        String escaped = json.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "").replace("\n", "\\n");
        return """
                {"candidates":[{"content":{"parts":[{"text":"%s"}]},"finishReason":"STOP"}],"modelVersion":"gemini-3.8-flash-001"}
                """.formatted(escaped);
    }

    private ConditionOpinion ask(String json) {
        server.expect(requestTo(URL)).andRespond(withSuccess(answer(json), MediaType.APPLICATION_JSON));
        return adapter.assess(PHOTOS, SPANISH);
    }

    @Test
    @DisplayName("HU11: asks for a rough range in soles, ignoring any price shown in the photos")
    void asksForAReferencePrice() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.contents[0].parts[5].text", containsString("Peruvian soles")))
                .andExpect(jsonPath("$.contents[0].parts[5].text", containsString("Ignore any price")))
                .andExpect(jsonPath("$.generationConfig.responseSchema.properties.price_min_pen.type").value("INTEGER"))
                .andExpect(jsonPath("$.generationConfig.responseSchema.properties.price_max_pen.nullable").value(true))
                .andRespond(withSuccess(answer("""
                        {"assessable":true,"score":"6","price_min_pen":120,"price_max_pen":180}
                        """), MediaType.APPLICATION_JSON));

        assertThat(adapter.assess(PHOTOS, SPANISH).price()).isEqualTo(new PriceEstimate(120, 180));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", ",\"price_min_pen\":null,\"price_max_pen\":null", ",\"price_min_pen\":\"120\",\"price_max_pen\":\"180\"",
            ",\"price_min_pen\":99.5,\"price_max_pen\":180", ",\"price_min_pen\":180,\"price_max_pen\":120",
            ",\"price_min_pen\":120"})
    @DisplayName("HU11: a missing or doubtful price is no price, and the score stands")
    void doubtfulPrice(String priceFields) {
        ConditionOpinion opinion = ask("{\"assessable\":true,\"score\":\"6\"" + priceFields + "}");

        assertThat(opinion.score()).isEqualTo("6");
        assertThat(opinion.price()).isNull();
    }

    @Test
    @DisplayName("HU11: sends the five photos with a schema limited to the closed scale, and the key only in a header")
    void asksForTheClosedScale() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(jsonPath("$.contents[0].parts", hasSize(6)))
                .andExpect(jsonPath("$.contents[0].parts[0].inlineData.mimeType").value("image/jpeg"))
                .andExpect(jsonPath("$.contents[0].parts[0].inlineData.data")
                        .value(Base64.getEncoder().encodeToString(new byte[]{1, 2, 0})))
                .andExpect(jsonPath("$.contents[0].parts[4].inlineData.mimeType").value("image/png"))
                .andExpect(jsonPath("$.contents[0].parts[5].text", containsString("Spanish")))
                .andExpect(jsonPath("$.generationConfig.responseMimeType").value("application/json"))
                .andExpect(jsonPath("$.generationConfig.responseSchema.properties.score.type").value("STRING"))
                .andExpect(jsonPath("$.generationConfig.responseSchema.properties.score.enum",
                        contains("10", "8", "6", "4", "2")))
                .andRespond(withSuccess(answer("""
                        {"assessable":true,"score":"6","observations":"Rayones visibles en la tapa."}
                        """), MediaType.APPLICATION_JSON));

        ConditionOpinion opinion = adapter.assess(PHOTOS, SPANISH);

        assertThat(opinion.score()).isEqualTo("6");
        assertThat(opinion.observations()).isEqualTo("Rayones visibles en la tapa.");
        assertThat(opinion.modelVersion()).isEqualTo("gemini-3.8-flash-001");
        server.verify();
    }

    @Test
    @DisplayName("HU11: the observations follow the app's language")
    void englishObservations() {
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.contents[0].parts[5].text", containsString("in English")))
                .andRespond(withSuccess(answer("{\"assessable\":true,\"score\":\"10\"}"), MediaType.APPLICATION_JSON));

        ConditionOpinion opinion = adapter.assess(PHOTOS, Locale.ENGLISH);

        assertThat(opinion.observations()).isNull();
        server.verify();
    }

    @Test
    @DisplayName("HU11: a score outside the scale is passed on as given, never rounded")
    void passesOnWhatTheModelSaid() {
        assertThat(ask("{\"assessable\":true,\"score\":\"7\"}").score()).isEqualTo("7");
        server.reset();
        assertThat(ask("{\"assessable\":true,\"score\":7.9}").score()).isEqualTo("7.9");
        server.reset();
        assertThat(ask("{\"assessable\":true,\"score\":8.0}").score()).isEqualTo("8.0");
        server.reset();
        assertThat(ask("{\"assessable\":true}").score()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"assessable\":false,\"score\":\"2\"}", "{\"score\":\"2\"}",
            "{\"assessable\":\"true\",\"score\":\"2\"}"})
    @DisplayName("HU11: photos the model could not judge give no score")
    void notAssessable(String json) {
        assertThat(ask(json).score()).isNull();
    }

    @Test
    @DisplayName("HU11: long observations are cut")
    void cutsObservations() {
        assertThat(ask("{\"assessable\":true,\"score\":\"4\",\"observations\":\"" + "a".repeat(900) + "\"}")
                .observations()).hasSize(500);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not json", "[1,2]", ""})
    @DisplayName("HU11: an unreadable answer is a controlled failure")
    void unreadableAnswer(String text) {
        assertThatThrownBy(() -> ask(text)).isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    @DisplayName("HU11: a blocked or empty answer gives no score")
    void blockedAnswer() {
        server.expect(requestTo(URL)).andRespond(withSuccess("{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}",
                MediaType.APPLICATION_JSON));

        assertThat(adapter.assess(PHOTOS, SPANISH).score()).isNull();
    }

    @Test
    @DisplayName("HU11: a busy provider is retried and then reported as unavailable")
    void busyProvider() {
        server.expect(times(3), requestTo(URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> adapter.assess(PHOTOS, SPANISH)).isInstanceOf(ServiceUnavailableException.class);
        server.verify();
    }

    @Test
    @DisplayName("HU11: without a key nothing is sent")
    void notConfigured() {
        GeminiConditionAdapter unconfigured =
                new GeminiConditionAdapter(RestClient.create(), new ObjectMapper(), " ", "m", 1);

        assertThat(unconfigured.isConfigured()).isFalse();
        assertThatThrownBy(() -> unconfigured.assess(PHOTOS, SPANISH)).isInstanceOf(ServiceUnavailableException.class);
    }
}
