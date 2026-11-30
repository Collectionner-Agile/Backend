package pe.collectioneer.recognition.interfaces.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;
import pe.collectioneer.recognition.domain.model.FeedbackVerdict;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionFeedback;
import pe.collectioneer.recognition.domain.model.VisualIdentification;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.recognition.domain.repository.VisionModelPort;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class RecognitionFeedbackIntegrationTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RecognitionAnalysisRepositoryPort analyses;

    @MockitoBean
    private VisionModelPort visionModel;

    private String token;

    @BeforeEach
    void setUp() throws Exception {
        when(visionModel.isConfigured()).thenReturn(true);
        when(visionModel.modelName()).thenReturn("gemini-test");
        when(visionModel.identify(any(), any(), anyList(), any())).thenReturn(new VisualIdentification(
                true, true, "Omega Speedmaster Professional", "watch", "Relojes", "Omega", "311.30",
                List.of("OMEGA"), List.of(), 0.9, List.of(), List.of("omega"), true, "gemini-test"));
        token = register("scanner");
    }

    private String register(String username) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(username, username + "@collectioneer.pe", "Password123!", username);
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("token").asText();
    }

    private UUID analyze(String bearer, Boolean consent) throws Exception {
        var request = multipart("/api/v1/recognition/analyze")
                .file(new MockMultipartFile("image", "scan.jpg", "image/jpeg", JPEG))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
        if (consent != null) request.param("training_consent", consent.toString());
        String body = mockMvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return UUID.fromString(objectMapper.readTree(body).get("analysis_id").asText());
    }

    private long createCollectible(String bearer, String extraJson) throws Exception {
        String body = mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Omega Speedmaster Professional\",\"description\":\"Cronografo manual\","
                                + "\"communityId\":1,\"value\":5000,\"category\":\"Relojes\"" + extraJson + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private org.springframework.test.web.servlet.ResultActions feedback(String bearer, Object analysisId, String json) throws Exception {
        return mockMvc.perform(post("/api/v1/recognition/" + analysisId + "/feedback")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    @Test
    @DisplayName("Every analysis is recorded, but the photo is kept only with training consent")
    void photoKeptOnlyWithConsent() throws Exception {
        UUID withoutConsent = analyze(token, null);
        UUID declined = analyze(token, false);
        UUID consented = analyze(token, true);

        RecognitionAnalysis recorded = analyses.findById(withoutConsent).orElseThrow();
        assertThat(recorded.productName()).isEqualTo("Omega Speedmaster Professional");
        assertThat(recorded.trainingConsent()).isFalse();
        assertThat(analyses.findTrainingImage(withoutConsent)).isEmpty();
        assertThat(analyses.findTrainingImage(declined)).isEmpty();

        assertThat(analyses.findById(consented).orElseThrow().trainingConsent()).isTrue();
        assertThat(analyses.findTrainingImage(consented).orElseThrow().content()).isEqualTo(JPEG);
    }

    @Test
    @DisplayName("Feedback is stored per analysis and a later answer replaces the earlier one")
    void feedbackIsStoredAndReplaced() throws Exception {
        long collectibleId = createCollectible(token, "");
        UUID id = analyze(token, true);

        feedback(token, id, "{\"verdict\":\"correct\",\"collectible_id\":" + collectibleId + ",\"implicit\":false}")
                .andExpect(status().isNoContent());
        assertThat(analyses.findFeedback(id).orElseThrow().verdict()).isEqualTo(FeedbackVerdict.CORRECT);

        feedback(token, id, "{\"verdict\":\"incorrect\",\"corrected_name\":\" Omega Seamaster \",\"corrected_category\":\"Relojes\"}")
                .andExpect(status().isNoContent());
        RecognitionFeedback stored = analyses.findFeedback(id).orElseThrow();
        assertThat(stored.verdict()).isEqualTo(FeedbackVerdict.INCORRECT);
        assertThat(stored.correctedName()).isEqualTo("Omega Seamaster");
        assertThat(stored.collectibleId()).isNull();
        assertThat(stored.implicit()).isFalse();
    }

    @Test
    @DisplayName("Another user's, an unknown or a malformed analysis id all answer 404")
    void cannotAnswerForeignAnalyses() throws Exception {
        UUID mine = analyze(token, false);
        String intruder = register("intruder");

        feedback(intruder, mine, "{\"verdict\":\"correct\"}").andExpect(status().isNotFound());
        feedback(token, UUID.randomUUID(), "{\"verdict\":\"correct\"}").andExpect(status().isNotFound());
        feedback(token, "not-a-uuid", "{\"verdict\":\"correct\"}").andExpect(status().isNotFound());
        assertThat(analyses.findFeedback(mine)).isEmpty();
    }

    @Test
    @DisplayName("Feedback requires authentication")
    void feedbackRequiresAuthentication() throws Exception {
        UUID id = analyze(token, false);
        mockMvc.perform(post("/api/v1/recognition/" + id + "/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verdict\":\"correct\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Invalid feedback is rejected with a precise error code")
    void invalidFeedbackIsRejected() throws Exception {
        UUID id = analyze(token, false);
        feedback(token, id, "{\"verdict\":\"maybe\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_FEEDBACK_VERDICT"));
        feedback(token, id, "{\"verdict\":\"chose_match\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("FEEDBACK_COLLECTIBLE_REQUIRED"));
        feedback(token, id, "{\"verdict\":\"chose_match\",\"collectible_id\":987654}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("FEEDBACK_COLLECTIBLE_NOT_FOUND"));
        feedback(token, id, "{\"verdict\":\"correct\",\"corrected_name\":\"Otra cosa\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("FEEDBACK_CORRECTION_NOT_ALLOWED"));
        feedback(token, id, "{}").andExpect(status().isBadRequest());
        assertThat(analyses.findFeedback(id)).isEmpty();
    }

    @Test
    @DisplayName("A piece published from a scan is linked to the author's own analysis only")
    void publishingLinksOwnAnalysis() throws Exception {
        UUID mine = analyze(token, true);
        long published = createCollectible(token, ",\"recognitionAnalysisId\":\"" + mine + "\"");
        assertThat(analyses.findById(mine).orElseThrow().publishedCollectibleId()).isEqualTo(published);

        String other = register("other");
        UUID theirs = analyze(other, false);
        createCollectible(token, ",\"recognitionAnalysisId\":\"" + theirs + "\"");
        createCollectible(token, ",\"recognitionAnalysisId\":\"garbage\"");
        assertThat(analyses.findById(theirs).orElseThrow().publishedCollectibleId()).isNull();
    }
}
