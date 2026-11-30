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
import pe.collectioneer.recognition.domain.model.EmbeddingCoverage;
import pe.collectioneer.recognition.domain.model.EmbeddingSpace;
import pe.collectioneer.recognition.domain.model.VisualIdentification;
import pe.collectioneer.recognition.domain.model.VisualNeighbour;
import pe.collectioneer.recognition.domain.repository.ImageEmbeddingPort;
import pe.collectioneer.recognition.domain.repository.MediaEmbeddingRepositoryPort;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.recognition.domain.repository.VisionModelPort;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Plan phase 4.4 end to end: the photo's nearest catalogue photos join the text match. The
 * embedding provider and pgvector are replaced by mocks (H2 has no vector type); their real
 * behaviour is covered by the adapter tests and MediaEmbeddingPostgresTest.
 */
@SpringBootTest(properties = {
        "recognition.hybrid.visual-weight=0.6",
        "recognition.hybrid.lexical-weight=0.3",
        "recognition.hybrid.category-weight=0.1"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class RecognitionHybridIntegrationTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1};

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private SpringDataUserRepository users;
    @Autowired private RecognitionAnalysisRepositoryPort analyses;

    @MockitoBean private VisionModelPort visionModel;
    @MockitoBean private ImageEmbeddingPort embedder;
    @MockitoBean private MediaEmbeddingRepositoryPort embeddings;

    private String admin;
    private long moonwatchId;

    @BeforeEach
    void setUp() throws Exception {
        when(visionModel.isConfigured()).thenReturn(true);
        when(visionModel.modelName()).thenReturn("gemini-test");
        when(visionModel.promptVersion()).thenReturn("v1");
        when(visionModel.promptVersions()).thenReturn(List.of("v1"));
        // The model reads only "Omega": the text alone cannot tell the two Omega pieces apart.
        when(visionModel.identify(any(), any(), anyList(), any())).thenReturn(new VisualIdentification(
                true, true, "Omega", "watch", "reloj", "Omega", null, List.of(), List.of(), 0.9,
                List.of(), List.of(), true, "gemini-test"));
        when(embedder.isConfigured()).thenReturn(true);
        when(embedder.modelName()).thenReturn("test-embed");
        when(embedder.provider()).thenReturn("test");
        when(embedder.supports(any())).thenReturn(true);
        when(embedder.embed(any(), any())).thenReturn(new float[EmbeddingSpace.DIMENSIONS]);
        when(embeddings.isAvailable()).thenReturn(true);

        admin = register("curator");
        users.findByUsername("curator").ifPresent(user -> {
            user.setRole("ROLE_ADMIN");
            users.save(user);
        });
        create("Omega Speedmaster Professional");
        create("Omega Seamaster Diver");
        moonwatchId = create("Moonwatch Apollo 1969");
        when(embeddings.nearest(eq("test-embed"), any(), anyInt()))
                .thenReturn(List.of(new VisualNeighbour(moonwatchId, 99, 0.97)));
    }

    private long create(String name) throws Exception {
        String body = mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"description\":\"Reloj\",\"communityId\":1,\"value\":5000,\"category\":\"Relojes\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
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

    @Test
    @DisplayName("A piece found only by its photos becomes the match; diagnostics show every signal")
    void visualNeighbourWins() throws Exception {
        JsonNode result = objectMapper.readTree(mockMvc.perform(multipart("/api/v1/recognition/analyze")
                        .file(new MockMultipartFile("image", "scan.jpg", "image/jpeg", JPEG))
                        .param("diagnostics", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        assertThat(result.get("catalog_match").get("collectible_id").asLong()).isEqualTo(moonwatchId);
        JsonNode diagnostics = result.get("diagnostics");
        assertThat(diagnostics.get("visual_search").get("status").asText()).isEqualTo("used");
        assertThat(diagnostics.get("visual_search").get("model").asText()).isEqualTo("test-embed");
        assertThat(diagnostics.get("visual_search").get("neighbours").asInt()).isEqualTo(1);
        assertThat(diagnostics.get("weights").get("visual").asDouble()).isEqualTo(0.6);
        JsonNode best = diagnostics.get("candidates").get(0);
        assertThat(best.get("collectible_id").asLong()).isEqualTo(moonwatchId);
        assertThat(best.get("visual").asDouble()).isEqualTo(0.97);
        assertThat(best.get("lexical").asDouble()).isZero();
        assertThat(diagnostics.get("candidates").get(1).get("visual").asDouble()).isZero();

        assertThat(analyses.findById(UUID.fromString(result.get("analysis_id").asText())).orElseThrow()
                .telemetry().visualModel()).isEqualTo("test-embed");
    }

    @Test
    @DisplayName("When visual search fails the answer is the text-only one, and says so")
    void fallsBackToText() throws Exception {
        when(embedder.embed(any(), any())).thenThrow(new pe.collectioneer.shared.domain.ServiceUnavailableException("x", "AI_EMBEDDINGS_TIMEOUT"));

        JsonNode result = objectMapper.readTree(mockMvc.perform(multipart("/api/v1/recognition/analyze")
                        .file(new MockMultipartFile("image", "scan.jpg", "image/jpeg", JPEG))
                        .param("diagnostics", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        JsonNode diagnostics = result.get("diagnostics");
        assertThat(diagnostics.get("visual_search").get("status").asText()).isEqualTo("error");
        assertThat(diagnostics.get("visual_search").get("error").asText()).isEqualTo("AI_EMBEDDINGS_TIMEOUT");
        assertThat(diagnostics.get("weights").get("visual").asDouble()).isZero();
        assertThat(diagnostics.get("candidates").get(0).has("visual")).isFalse();
        for (JsonNode candidate : diagnostics.get("candidates")) {
            assertThat(candidate.get("collectible_id").asLong()).isNotEqualTo(moonwatchId);
        }
        assertThat(analyses.findById(UUID.fromString(result.get("analysis_id").asText())).orElseThrow()
                .telemetry().visualModel()).isNull();
    }

    @Test
    @DisplayName("Admins see the visual search config and the indexing progress")
    void adminEndpoints() throws Exception {
        when(embeddings.coverage("test-embed")).thenReturn(
                new EmbeddingCoverage("test-embed", 10, 10, 7, 1, 1, 1, List.of("AI_EMBEDDINGS_TIMEOUT")));
        when(embeddings.retryFailed("test-embed")).thenReturn(1);

        mockMvc.perform(get("/api/v1/admin/recognition/config").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visual_search.enabled").value(true))
                .andExpect(jsonPath("$.visual_search.model").value("test-embed"))
                .andExpect(jsonPath("$.visual_search.weights.lexical").value(0.3))
                .andExpect(jsonPath("$.visual_search.neighbours").value(20));
        mockMvc.perform(get("/api/v1/admin/recognition/embeddings").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(7))
                .andExpect(jsonPath("$.coverage").value(0.778))
                .andExpect(jsonPath("$.recent_errors[0]").value("AI_EMBEDDINGS_TIMEOUT"));
        mockMvc.perform(post("/api/v1/admin/recognition/embeddings/retry-failed").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requeued").value(1));
    }
}
