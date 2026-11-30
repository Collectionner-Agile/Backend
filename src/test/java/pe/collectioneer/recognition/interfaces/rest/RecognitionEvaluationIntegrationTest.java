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
import pe.collectioneer.identity.infrastructure.persistence.SpringDataUserRepository;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.VisualIdentification;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.recognition.domain.repository.VisionModelPort;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "recognition.thresholds.strong-match=0.70",
        "recognition.cost.input-usd-per-million=1.0"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class RecognitionEvaluationIntegrationTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SpringDataUserRepository users;

    @Autowired
    private RecognitionAnalysisRepositoryPort analyses;

    @MockitoBean
    private VisionModelPort visionModel;

    private String collector;
    private String admin;

    private static VisualIdentification omega(String promptVersion) {
        return new VisualIdentification(true, true, "Omega Speedmaster", "watch", "reloj", "Omega", null,
                List.of(), List.of(), 0.9, List.of(), List.of("omega"), true, "gemini-test", promptVersion, 1200, 150);
    }

    @BeforeEach
    void setUp() throws Exception {
        when(visionModel.isConfigured()).thenReturn(true);
        when(visionModel.modelName()).thenReturn("gemini-test");
        when(visionModel.promptVersion()).thenReturn("v1");
        when(visionModel.promptVersions()).thenReturn(List.of("v1", "v2"));
        when(visionModel.identify(any(), any(), anyList(), any())).thenReturn(omega("v1"));
        when(visionModel.identify(any(), any(), anyList(), any(), eq("v2"))).thenReturn(omega("v2"));
        collector = register("collector");
        admin = register("evaluator");
        users.findByUsername("evaluator").ifPresent(user -> {
            user.setRole("ROLE_ADMIN");
            users.save(user);
        });
        mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + collector)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Omega Speedmaster Professional\",\"description\":\"Cronografo\",\"communityId\":1,\"value\":5000,\"category\":\"Relojes\"}"))
                .andExpect(status().isCreated());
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

    private JsonNode analyze(String bearer, String... params) throws Exception {
        var request = multipart("/api/v1/recognition/analyze")
                .file(new MockMultipartFile("image", "scan.jpg", "image/jpeg", JPEG))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
        for (int i = 0; i < params.length; i += 2) request.param(params[i], params[i + 1]);
        return objectMapper.readTree(mockMvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    @Test
    @DisplayName("Administrators get raw signals and can try another prompt; telemetry is recorded")
    void adminDiagnostics() throws Exception {
        JsonNode result = analyze(admin, "diagnostics", "true", "prompt_version", "v2");
        JsonNode diagnostics = result.get("diagnostics");
        assertThat(diagnostics.get("prompt_version").asText()).isEqualTo("v2");
        assertThat(diagnostics.get("input_tokens").asInt()).isEqualTo(1200);
        assertThat(diagnostics.get("thresholds").get("strong_match").asDouble()).isEqualTo(0.70);
        assertThat(diagnostics.get("candidates").get(0).get("name").asText()).isEqualTo("Omega Speedmaster Professional");
        assertThat(diagnostics.get("candidates").get(0).get("category_slug").asText()).isEqualTo("reloj");
        // "Professional" was not read: one word in three is too much to take the name as agreed.
        assertThat(diagnostics.get("candidates").get(0).path("names_agree").isBoolean()).isTrue();
        assertThat(diagnostics.get("candidates").get(0).path("names_agree").asBoolean()).isFalse();
        verify(visionModel).identify(any(), any(), anyList(), any(), eq("v2"));

        RecognitionAnalysis stored = analyses.findById(UUID.fromString(result.get("analysis_id").asText())).orElseThrow();
        assertThat(stored.telemetry().promptVersion()).isEqualTo("v2");
        assertThat(stored.telemetry().latencyMs()).isNotNull();
        assertThat(stored.telemetry().outputTokens()).isEqualTo(150);
    }

    @Test
    @DisplayName("Everyone else gets the normal answer: the evaluation parameters are ignored")
    void othersIgnored() throws Exception {
        JsonNode result = analyze(collector, "diagnostics", "true", "prompt_version", "v2");
        assertThat(result.has("diagnostics")).isFalse();
        verify(visionModel, never()).identify(any(), any(), anyList(), any(), any());
        assertThat(analyses.findById(UUID.fromString(result.get("analysis_id").asText())).orElseThrow()
                .telemetry().promptVersion()).isEqualTo("v1");
    }

    @Test
    @DisplayName("An unknown prompt version is a clear 400 for administrators")
    void unknownPrompt() throws Exception {
        mockMvc.perform(multipart("/api/v1/recognition/analyze")
                        .file(new MockMultipartFile("image", "scan.jpg", "image/jpeg", JPEG))
                        .param("prompt_version", "v9")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_PROMPT_VERSION"));
    }

    @Test
    @DisplayName("Metrics and evaluation config are admin-only and reflect recorded analyses")
    void metricsAndConfig() throws Exception {
        analyze(collector);
        analyze(collector);
        mockMvc.perform(get("/api/v1/admin/recognition/metrics").header(HttpHeaders.AUTHORIZATION, "Bearer " + collector))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/recognition/metrics").param("weeks", "1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.analyses").value(2))
                .andExpect(jsonPath("$.totals.input_tokens").value(2400))
                .andExpect(jsonPath("$.totals.estimated_cost_usd").value(0.0024))
                .andExpect(jsonPath("$.categories[0].key").value("reloj"))
                .andExpect(jsonPath("$.versions[0].key").value("gemini-test · v1"));
        mockMvc.perform(get("/api/v1/admin/recognition/config").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prompt_versions[1]").value("v2"))
                .andExpect(jsonPath("$.thresholds.strong_match").value(0.70));
    }
}
