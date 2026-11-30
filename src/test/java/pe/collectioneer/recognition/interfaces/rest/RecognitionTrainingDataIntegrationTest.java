package pe.collectioneer.recognition.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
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
import pe.collectioneer.recognition.domain.model.VisualIdentification;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.recognition.domain.repository.VisionModelPort;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class RecognitionTrainingDataIntegrationTest {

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
                true, true, "Game Boy Color", "handheld", "Videojuegos Retro", "Nintendo", "CGB-001",
                List.of("NINTENDO"), List.of(), 0.9, List.of(), List.of("game boy"), true, "gemini-test"));
        token = register("collector");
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

    private UUID analyze(String bearer, boolean consent) throws Exception {
        String body = mockMvc.perform(multipart("/api/v1/recognition/analyze")
                        .file(new MockMultipartFile("image", "scan.jpg", "image/jpeg", JPEG))
                        .param("training_consent", Boolean.toString(consent))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(objectMapper.readTree(body).get("analysis_id").asText());
    }

    private void answer(String bearer, UUID analysisId) throws Exception {
        mockMvc.perform(post("/api/v1/recognition/" + analysisId + "/feedback")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verdict\":\"incorrect\",\"corrected_category\":\"Consolas\"}"))
                .andExpect(status().isNoContent());
    }

    private JsonNode history(String bearer, int page, int size) throws Exception {
        String body = mockMvc.perform(get("/api/v1/recognition/history")
                        .param("page", Integer.toString(page))
                        .param("size", Integer.toString(size))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    @Test
    @DisplayName("Withdrawing consent deletes the user's photos and answers and keeps the analyses")
    void withdrawingConsentDeletesTrainingData() throws Exception {
        UUID consented = analyze(token, true);
        UUID declined = analyze(token, false);
        answer(token, consented);

        String otherToken = register("other");
        UUID othersPhoto = analyze(otherToken, true);

        mockMvc.perform(delete("/api/v1/recognition/training-data")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted_photos").value(1))
                .andExpect(jsonPath("$.deleted_feedback").value(1));

        assertThat(analyses.findTrainingImage(consented)).isEmpty();
        assertThat(analyses.findFeedback(consented)).isEmpty();
        assertThat(analyses.findById(consented)).hasValueSatisfying(a -> assertThat(a.trainingConsent()).isFalse());
        assertThat(analyses.findById(declined)).isPresent();
        // Someone else's consent is untouched.
        assertThat(analyses.findTrainingImage(othersPhoto)).isPresent();
    }

    @Test
    @DisplayName("Withdrawing consent requires authentication and is idempotent")
    void withdrawingTwice() throws Exception {
        mockMvc.perform(delete("/api/v1/recognition/training-data")).andExpect(status().isUnauthorized());
        analyze(token, true);
        for (int expected : new int[]{1, 0}) {
            mockMvc.perform(delete("/api/v1/recognition/training-data")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.deleted_photos").value(expected));
        }
    }

    @Test
    @DisplayName("History lists only the caller's analyses, newest first, with paging")
    void historyIsOwnAndPaged() throws Exception {
        UUID first = analyze(token, true);
        UUID second = analyze(token, false);
        UUID third = analyze(token, false);
        answer(token, first);
        analyze(register("other"), true);

        JsonNode page0 = history(token, 0, 2);
        assertThat(page0.get("has_more").asBoolean()).isTrue();
        assertThat(page0.get("items")).hasSize(2);
        assertThat(page0.get("items").get(0).get("analysis_id").asText()).isEqualTo(third.toString());
        assertThat(page0.get("items").get(1).get("analysis_id").asText()).isEqualTo(second.toString());

        JsonNode page1 = history(token, 1, 2);
        assertThat(page1.get("has_more").asBoolean()).isFalse();
        JsonNode oldest = page1.get("items").get(0);
        assertThat(oldest.get("analysis_id").asText()).isEqualTo(first.toString());
        assertThat(oldest.get("photo_kept").asBoolean()).isTrue();
        assertThat(oldest.get("training_consent").asBoolean()).isTrue();
        assertThat(oldest.get("feedback").get("verdict").asText()).isEqualTo("incorrect");
        assertThat(oldest.get("feedback").get("corrected_category").asText()).isEqualTo("Consolas");
    }

    @Test
    @DisplayName("History rejects oversized pages")
    void historyRejectsBadPaging() throws Exception {
        mockMvc.perform(get("/api/v1/recognition/history")
                        .param("size", "500")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_PAGE"));
    }
}
