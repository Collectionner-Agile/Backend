package pe.collectioneer.recognition.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import pe.collectioneer.catalog.interfaces.rest.PieceIntegrationSupport;
import pe.collectioneer.recognition.domain.model.ConditionOpinion;
import pe.collectioneer.recognition.domain.model.ConditionPhoto;
import pe.collectioneer.recognition.domain.repository.ConditionModelPort;
import pe.collectioneer.recognition.domain.repository.VisionModelPort;
import pe.collectioneer.shared.domain.PriceEstimate;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HU11: the optional condition score from five photos, and publishing with or without it, on the
 * real schema. The vision provider is faked: nothing here reaches Gemini.
 */
@TestPropertySource(properties = "recognition.rate-limit.max-requests=3")
class ConditionAssessmentIntegrationTest extends PieceIntegrationSupport {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1};

    @MockitoBean private ConditionModelPort conditionModel;
    @MockitoBean private VisionModelPort visionModel;

    @BeforeEach
    void workingModel() {
        when(conditionModel.isConfigured()).thenReturn(true);
        when(conditionModel.modelName()).thenReturn("gemini-test");
        answers("8");
    }

    private void answers(String score) {
        when(conditionModel.assess(anyList(), any()))
                .thenReturn(new ConditionOpinion(score, "Marcas leves en la caja.", "gemini-test-001"));
    }

    // --- HU11: the assessment ---------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"10,Excelente", "8,Muy bueno", "6,Bueno", "4,Regular", "2,Deficiente"})
    @DisplayName("HU11-E1: five photos get one score of the closed scale with its label")
    void fivePhotosGetAScore(int score, String label) throws Exception {
        answers(String.valueOf(score));

        JsonNode result = body(assess(owner, 5).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.score").value(score))
                .andExpect(jsonPath("$.label").value(label))
                .andExpect(jsonPath("$.observations").value("Marcas leves en la caja."))
                .andExpect(jsonPath("$.model_version").value("gemini-test-001")));

        assertThat(UUID.fromString(result.get("assessment_id").asText())).isNotNull();
        assertThat(Instant.parse(result.get("assessed_at").asText())).isBeforeOrEqualTo(Instant.now());
    }

    @Test
    @DisplayName("HU11-E1: the model gets the five photos, with the type read from their bytes, in the app's language")
    void theModelSeesEveryPhoto() throws Exception {
        assess(owner, 5).andExpect(status().isOk());

        var photos = org.mockito.ArgumentCaptor.<List<ConditionPhoto>>captor();
        var language = org.mockito.ArgumentCaptor.forClass(java.util.Locale.class);
        verify(conditionModel).assess(photos.capture(), language.capture());
        assertThat(photos.getValue()).hasSize(5).allSatisfy(photo -> assertThat(photo.mimeType()).isEqualTo("image/jpeg"));
        assertThat(photos.getValue()).extracting(photo -> photo.content()[photo.content().length - 1])
                .containsExactly((byte) 0, (byte) 1, (byte) 2, (byte) 3, (byte) 4);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 4, 6})
    @DisplayName("HU11: anything but five photos is refused before the model is asked")
    void exactlyFivePhotos(int photos) throws Exception {
        assess(owner, photos).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CONDITION_FIVE_PHOTOS_REQUIRED"));
        verify(conditionModel, never()).assess(anyList(), any());
    }

    @Test
    @DisplayName("HU11: an empty file does not count as one of the five photos")
    void emptyPhoto() throws Exception {
        MockMultipartHttpServletRequestBuilder request = photos(4);
        request.file(new MockMultipartFile("images", "empty.jpg", "image/jpeg", new byte[0]));

        send(request, owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CONDITION_FIVE_PHOTOS_REQUIRED"));
    }

    @Test
    @DisplayName("HU11: the photos follow the same type and size limits as a scan")
    void typeAndSizeLimits() throws Exception {
        MockMultipartHttpServletRequestBuilder fake = photos(4);
        fake.file(new MockMultipartFile("images", "fake.jpg", "image/jpeg", "<svg/> pretending".getBytes()));
        send(fake, owner).andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_IMAGE_TYPE"));

        byte[] large = new byte[5 * 1024 * 1024 + 1];
        System.arraycopy(JPEG, 0, large, 0, JPEG.length);
        MockMultipartHttpServletRequestBuilder heavy = photos(4);
        heavy.file(new MockMultipartFile("images", "large.jpg", "image/jpeg", large));
        send(heavy, owner).andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.errorCode").value("IMAGE_TOO_LARGE"));

        verify(conditionModel, never()).assess(anyList(), any());
    }

    @Test
    @DisplayName("HU11: assessing needs a session")
    void needsASession() throws Exception {
        mockMvc.perform(photos(5)).andExpect(status().isUnauthorized());
        verify(conditionModel, never()).assess(anyList(), any());
    }

    // --- HU11: controlled failures ----------------------------------------------------------

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"7", "9", "0", "1", "5", "12", "8.5", "8.0", "-2", "Excelente", "", " 8", "08"})
    @DisplayName("HU11: an answer outside the scale is a failed assessment, never rounded")
    void outsideTheScale(String answer) throws Exception {
        answers(answer);
        int before = storedAssessments();

        assess(owner, 5).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("CONDITION_UNAVAILABLE"))
                .andExpect(jsonPath("$.score").doesNotExist());

        assertThat(storedAssessments()).isEqualTo(before);
    }

    @Test
    @DisplayName("HU11: with the AI disabled the answer is CONDITION_UNAVAILABLE")
    void aiDisabled() throws Exception {
        when(conditionModel.isConfigured()).thenReturn(false);

        assess(owner, 5).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("CONDITION_UNAVAILABLE"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("sin valorización")));
        verify(conditionModel, never()).assess(anyList(), any());
    }

    @Test
    @DisplayName("HU11: a failing AI gets a controlled answer and the piece can still be published without score")
    void aiFailureNeverBlocksPublishing() throws Exception {
        when(conditionModel.assess(anyList(), any()))
                .thenThrow(new ServiceUnavailableException("tarde", "AI_TIMEOUT"))
                .thenThrow(new IllegalStateException("unexpected"));
        for (int i = 0; i < 2; i++) {
            assess(owner, 5).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.errorCode").value("CONDITION_UNAVAILABLE"));
        }

        send(owner, post("/api/v1/collectibles"), pieceJson("Sin valorizar", null)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.aiCondition").value((Object) null));
    }

    @Test
    @DisplayName("HU11: assessments share the scan quota; a provider that never answered does not use it up")
    void quota() throws Exception {
        when(conditionModel.assess(anyList(), any()))
                .thenThrow(new ServiceUnavailableException("tarde", "AI_TIMEOUT"))
                .thenThrow(new ServiceUnavailableException("tarde", "AI_TIMEOUT"))
                .thenThrow(new ServiceUnavailableException("tarde", "AI_TIMEOUT"))
                .thenReturn(new ConditionOpinion("6", null, "gemini-test-001"))
                // An answer that cannot be used was still paid for.
                .thenReturn(new ConditionOpinion("7", null, "gemini-test-001"))
                .thenReturn(new ConditionOpinion(null, null, "gemini-test-001"));
        for (int i = 0; i < 3; i++) assess(owner, 5).andExpect(status().isServiceUnavailable());
        assess(owner, 5).andExpect(status().isOk()).andExpect(jsonPath("$.observations").value((Object) null));
        assess(owner, 5).andExpect(status().isServiceUnavailable());
        assess(owner, 5).andExpect(status().isServiceUnavailable());

        assess(owner, 5).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_EXCEEDED"))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
        assess(other, 5).andExpect(status().isServiceUnavailable());
    }

    // --- HU11: the reference price ----------------------------------------------------------

    private void answersWithPrice(PriceEstimate price) {
        when(conditionModel.assess(anyList(), any()))
                .thenReturn(new ConditionOpinion("8", "Marcas leves en la caja.", "gemini-test-001", price));
    }

    @Test
    @DisplayName("HU11: the reference price comes with the score and is published with it")
    void referencePriceIsPublished() throws Exception {
        answersWithPrice(new PriceEstimate(120, 180));

        JsonNode assessment = body(assess(owner, 5).andExpect(status().isOk())
                .andExpect(jsonPath("$.price_estimate.min").value(120))
                .andExpect(jsonPath("$.price_estimate.max").value(180))
                .andExpect(jsonPath("$.price_estimate.currency").value("PEN")));

        long id = body(send(owner, post("/api/v1/collectibles"),
                pieceJson("Con precio", assessment.get("assessment_id").asText()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.aiCondition.priceEstimate.min").value(120))).get("id").asLong();

        JsonNode read = body(mockMvc.perform(get("/api/v1/collectibles/" + id)).andExpect(status().isOk()));
        assertThat(read.at("/aiCondition/priceEstimate/max").asInt()).isEqualTo(180);
        assertThat(read.at("/aiCondition/priceEstimate/currency").asText()).isEqualTo("PEN");
    }

    @Test
    @DisplayName("HU11: the AI's price never becomes the piece's declared value")
    void referencePriceIsNotTheValue() throws Exception {
        String declared = body(send(owner, post("/api/v1/collectibles"), pieceJson("Sin IA", null))
                .andExpect(status().isCreated())).get("value").asText();
        answersWithPrice(new PriceEstimate(5000, 9000));

        JsonNode published = body(send(owner, post("/api/v1/collectibles"), pieceJson("Con IA", newAssessment(owner)))
                .andExpect(status().isCreated()));

        assertThat(published.get("value").asText()).isEqualTo(declared);
    }

    @Test
    @DisplayName("HU11: without a price the score stands, and the piece carries none")
    void noReferencePrice() throws Exception {
        JsonNode assessment = body(assess(owner, 5).andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(8))
                .andExpect(jsonPath("$.price_estimate").value((Object) null)));

        send(owner, post("/api/v1/collectibles"), pieceJson("Sin precio", assessment.get("assessment_id").asText()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.aiCondition.score").value(8))
                .andExpect(jsonPath("$.aiCondition.priceEstimate").value((Object) null));
    }

    @ParameterizedTest
    @CsvSource(value = {"120,180,true", "50,50,true", "100,1000,true", "1,1000000,false", "100,1001,false",
            "180,120,false", "0,50,false", "-5,50,false", "10,1000001,false", "null,50,false", "50,null,false"},
            nullValues = "null")
    @DisplayName("HU11: only a usable range counts as a price")
    void usableRanges(Long min, Long max, boolean usable) {
        assertThat(PriceEstimate.of(min, max).isPresent()).isEqualTo(usable);
    }

    // --- HU11: publishing -------------------------------------------------------------------

    @Test
    @DisplayName("HU11: skipping the assessment publishes without a score")
    void publishWithoutScore() throws Exception {
        assertThat(current().get("aiCondition").isNull()).isTrue();
    }

    @Test
    @DisplayName("HU11-E1: publishing with an own assessment shows its score everywhere the piece is read")
    void publishWithScore() throws Exception {
        JsonNode assessment = body(assess(owner, 5).andExpect(status().isOk()));

        JsonNode published = body(send(owner, post("/api/v1/collectibles"),
                pieceJson("Valorizada", assessment.get("assessment_id").asText()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.aiCondition.score").value(8))
                .andExpect(jsonPath("$.aiCondition.label").value("Muy bueno"))
                .andExpect(jsonPath("$.aiCondition.assessedAt").isNotEmpty()));

        long id = published.get("id").asLong();
        mockMvc.perform(get("/api/v1/collectibles/" + id)).andExpect(jsonPath("$.aiCondition.score").value(8));
        JsonNode found = body(mockMvc.perform(get("/api/v1/collectibles/search?q=Valorizada")));
        assertThat(found.get("items").get(0).get("aiCondition").get("score").asInt()).isEqualTo(8);
    }

    @Test
    @DisplayName("HU11: the score cannot be sent, nor changed by editing, selling or reviewing")
    void scoreCannotBeEdited() throws Exception {
        String forged = "\"aiCondition\":{\"score\":10,\"label\":\"Excelente\"},\"conditionScore\":10,"
                + "\"aiConditionScore\":10,\"score\":10";
        send(owner, post("/api/v1/collectibles"), "{\"name\":\"Forjada\",\"description\":\"x\",\"value\":1,"
                + "\"communityId\":" + community + "," + forged + "}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.aiCondition").value((Object) null));

        long id = publishedWithAssessment();
        send(owner, put("/api/v1/collectibles/" + id), "{\"name\":\"Renombrada\",\"description\":\"y\",\"value\":2,"
                + forged + ",\"conditionAssessmentId\":\"" + UUID.randomUUID() + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.aiCondition.score").value(8));
        send(owner, put("/api/v1/collectibles/" + piece), "{\"name\":\"Otra\",\"description\":\"y\",\"value\":2,"
                + forged + "}").andExpect(status().isOk()).andExpect(jsonPath("$.aiCondition").value((Object) null));
        send(owner, post("/api/v1/sales"), "{\"collectibleId\":" + id + ",\"price\":5}")
                .andExpect(status().isCreated());
        send(other, post("/api/v1/collectibles/" + id + "/reviews"), "{\"content\":\"Bien\",\"rating\":4}")
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/collectibles/" + id)).andExpect(jsonPath("$.aiCondition.score").value(8))
                .andExpect(jsonPath("$.aiCondition.label").value("Muy bueno"));
    }

    @Test
    @DisplayName("HU11: an assessment is used once, even if the piece is deleted afterwards")
    void usedOnce() throws Exception {
        String assessment = newAssessment(owner);
        long first = body(send(owner, post("/api/v1/collectibles"), pieceJson("Primera", assessment))
                .andExpect(status().isCreated())).get("id").asLong();

        assertRefused(owner, assessment);
        send(owner, delete("/api/v1/collectibles/" + first), "").andExpect(status().isNoContent());
        assertRefused(owner, assessment);
    }

    @Test
    @DisplayName("HU11: somebody else's, unknown or malformed assessments are refused and nothing is published")
    void onlyOwnAssessments() throws Exception {
        String assessment = newAssessment(owner);

        assertRefused(other, assessment);
        assertRefused(owner, UUID.randomUUID().toString());
        assertRefused(owner, "not-a-uuid");

        // The author can still use it.
        send(owner, post("/api/v1/collectibles"), pieceJson("Del autor", assessment)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("HU11: two pieces published at once with one assessment: only one gets it")
    void oneAssessmentTwoPiecesAtOnce() throws Exception {
        String assessment = newAssessment(owner);
        int before = pieces();

        var results = overlap(() -> send(owner, post("/api/v1/collectibles"), pieceJson("Uno", assessment)),
                () -> send(owner, post("/api/v1/collectibles"), pieceJson("Dos", assessment)));

        results.first().andExpect(status().isCreated());
        results.second().andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CONDITION_ASSESSMENT_INVALID"));
        assertThat(pieces()).isEqualTo(before + 1);
    }

    @Test
    @DisplayName("HU11: no photo is stored")
    void photosAreNotStored() throws Exception {
        int media = jdbc.queryForObject("SELECT COUNT(*) FROM media_assets", Integer.class);
        int training = jdbc.queryForObject("SELECT COUNT(*) FROM recognition_training_images", Integer.class);

        newAssessment(owner);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM media_assets", Integer.class)).isEqualTo(media);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recognition_training_images", Integer.class))
                .isEqualTo(training);
        assertThat(jdbc.queryForList("SELECT column_name FROM information_schema.columns "
                + "WHERE table_name = 'condition_assessments' AND data_type = 'bytea'", String.class)).isEmpty();
    }

    @Test
    @DisplayName("HU11: deleting the account removes its assessments; published pieces keep their score")
    void accountDeletion() throws Exception {
        long id = publishedWithAssessment();
        newAssessment(owner);
        long ownerId = body(send(owner, get("/api/v1/auth/me"), "")).get("id").asLong();

        send(owner, post("/api/v1/auth/delete-account"), "{\"currentPassword\":\"" + PASSWORD + "\"}")
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM condition_assessments WHERE user_id = ?",
                Integer.class, ownerId)).isZero();
        mockMvc.perform(get("/api/v1/collectibles/" + id)).andExpect(jsonPath("$.aiCondition.score").value(8));
    }

    // --- helpers ----------------------------------------------------------------------------

    /** A request with {@code count} photos that differ in their last byte. */
    private MockMultipartHttpServletRequestBuilder photos(int count) {
        MockMultipartHttpServletRequestBuilder request = multipart("/api/v1/recognition/condition");
        for (int i = 0; i < count; i++) {
            byte[] bytes = java.util.Arrays.copyOf(JPEG, JPEG.length + 1);
            bytes[JPEG.length] = (byte) i;
            // The declared type is not trusted.
            request.file(new MockMultipartFile("images", "photo" + i + ".bin", "application/octet-stream", bytes));
        }
        if (count == 0) request.file(new MockMultipartFile("other", "x.jpg", "image/jpeg", JPEG));
        return request;
    }

    private ResultActions send(MockMultipartHttpServletRequestBuilder request, String bearer) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer));
    }

    private ResultActions assess(String bearer, int count) throws Exception {
        return send(photos(count), bearer);
    }

    private String newAssessment(String bearer) throws Exception {
        return body(assess(bearer, 5).andExpect(status().isOk())).get("assessment_id").asText();
    }

    private long publishedWithAssessment() throws Exception {
        return body(send(owner, post("/api/v1/collectibles"), pieceJson("Con nota", newAssessment(owner)))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private String pieceJson(String name, String assessment) {
        return "{\"name\":\"" + name + "\",\"description\":\"x\",\"value\":10,\"communityId\":" + community
                + (assessment == null ? "" : ",\"conditionAssessmentId\":\"" + assessment + "\"") + "}";
    }

    private void assertRefused(String bearer, String assessment) throws Exception {
        int before = pieces();
        send(bearer, post("/api/v1/collectibles"), pieceJson("Rechazada", assessment))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CONDITION_ASSESSMENT_INVALID"));
        assertThat(pieces()).isEqualTo(before);
    }

    private int pieces() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM collectibles", Integer.class);
    }

    private int storedAssessments() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM condition_assessments", Integer.class);
    }
}
