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
import pe.collectioneer.recognition.domain.model.VisualIdentification;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.recognition.domain.repository.VisionModelPort;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class RecognitionCurationIntegrationTest {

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

    @BeforeEach
    void setUp() throws Exception {
        when(visionModel.isConfigured()).thenReturn(true);
        when(visionModel.modelName()).thenReturn("gemini-test");
        identify("Omega Speedmaster", "Relojes", 0.9);
        collector = register("collector");
        admin = register("curator");
        users.findByUsername("curator").ifPresent(user -> {
            user.setRole("ROLE_ADMIN");
            users.save(user);
        });
    }

    private void identify(String name, String catalogCategory, double confidence) {
        when(visionModel.identify(any(), any(), anyList(), any())).thenReturn(new VisualIdentification(
                true, true, name, "thing", catalogCategory, null, null,
                List.of(), List.of(), confidence, List.of(), List.of(), true, "gemini-test"));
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

    private JsonNode analyze(boolean consent) throws Exception {
        String body = mockMvc.perform(multipart("/api/v1/recognition/analyze")
                        .file(new MockMultipartFile("image", "scan.jpg", "image/jpeg", JPEG))
                        .param("training_consent", Boolean.toString(consent))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + collector))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    private JsonNode queue(String status) throws Exception {
        String body = mockMvc.perform(get("/api/v1/admin/recognition/review").param("status", status)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    @Test
    @DisplayName("The taxonomy is public, localized and seeded from the JSON file")
    void categoriesArePublic() throws Exception {
        mockMvc.perform(get("/api/v1/categories").header(HttpHeaders.ACCEPT_LANGUAGE, "en"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(8))
                .andExpect(jsonPath("$[0].slug").value("videojuego"))
                .andExpect(jsonPath("$[0].name").value("Video games"))
                .andExpect(jsonPath("$[0].name_es").value("Videojuegos"));
    }

    @Test
    @DisplayName("The model gets taxonomy slugs and its answer is resolved to one")
    void analysisResolvesSlug() throws Exception {
        JsonNode result = analyze(true);
        assertThat(result.get("category_slug").asText()).isEqualTo("reloj");
        assertThat(result.get("catalog_category").asText()).isEqualTo("Relojes");
        verify(visionModel).identify(any(), any(), org.mockito.ArgumentMatchers.argThat(list ->
                list.contains("reloj") && list.contains("carta-tcg") && list.size() == 8), any());
        UUID id = UUID.fromString(result.get("analysis_id").asText());
        assertThat(analyses.findById(id).orElseThrow().categorySlug()).isEqualTo("reloj");
    }

    @Test
    @DisplayName("A correction is stored with its slug; an unknown slug is rejected")
    void correctionSlug() throws Exception {
        String id = analyze(true).get("analysis_id").asText();
        mockMvc.perform(post("/api/v1/recognition/" + id + "/feedback")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + collector)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verdict\":\"incorrect\",\"corrected_category\":\"Relojería vintage\"}"))
                .andExpect(status().isNoContent());
        assertThat(analyses.findFeedback(UUID.fromString(id)).orElseThrow().correctedCategorySlug()).isEqualTo("reloj");

        mockMvc.perform(post("/api/v1/recognition/" + id + "/feedback")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + collector)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verdict\":\"incorrect\",\"corrected_category_slug\":\"no-existe\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("FEEDBACK_CATEGORY_NOT_FOUND"));
    }

    @Test
    @DisplayName("Only administrators reach the curation queue")
    void adminsOnly() throws Exception {
        mockMvc.perform(get("/api/v1/admin/recognition/review").header(HttpHeaders.AUTHORIZATION, "Bearer " + collector))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/recognition/review")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Queue: consented photos only, 'said wrong' first; reviewing moves it to reviewed")
    void reviewFlow() throws Exception {
        identify("Omega Speedmaster", "Relojes", 0.95);
        String routine = analyze(true).get("analysis_id").asText();
        analyze(false); // no photo kept, never in the queue
        identify("Funko Pop", "figura", 0.95);
        String saidWrong = analyze(true).get("analysis_id").asText();
        mockMvc.perform(post("/api/v1/recognition/" + saidWrong + "/feedback")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + collector)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"verdict\":\"incorrect\",\"corrected_category_slug\":\"memorabilia\"}"))
                .andExpect(status().isNoContent());

        JsonNode pending = queue("pending");
        assertThat(pending.get("items")).hasSize(2);
        JsonNode first = pending.get("items").get(0);
        assertThat(first.get("analysis_id").asText()).isEqualTo(saidWrong);
        assertThat(first.get("priority").asText()).isEqualTo("user_said_wrong");
        assertThat(first.get("suggested_label").asText()).isEqualTo("memorabilia");
        assertThat(first.get("predicted_slug").asText()).isEqualTo("figura");
        assertThat(first.has("user_id")).isFalse();
        assertThat(pending.get("items").get(1).get("analysis_id").asText()).isEqualTo(routine);

        mockMvc.perform(get("/api/v1/admin/recognition/" + saidWrong + "/photo")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(content().bytes(JPEG));

        mockMvc.perform(put("/api/v1/admin/recognition/" + saidWrong + "/review")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"corrected\",\"label_slug\":\"memorabilia\",\"note\":\"camiseta firmada\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("corrected"))
                .andExpect(jsonPath("$.label_slug").value("memorabilia"));

        assertThat(queue("pending").get("items")).hasSize(1);
        JsonNode reviewed = queue("reviewed");
        assertThat(reviewed.get("items").get(0).get("review").get("note").asText()).isEqualTo("camiseta firmada");
    }

    @Test
    @DisplayName("Reviews are validated: label required unless discarded, slug must exist, photo must exist")
    void reviewValidation() throws Exception {
        String id = analyze(true).get("analysis_id").asText();
        String withoutPhoto = analyze(false).get("analysis_id").asText();
        record Case(String target, String json, int status, String code) {
        }
        for (Case c : List.of(
                new Case(id, "{\"decision\":\"accepted\"}", 400, "REVIEW_LABEL_REQUIRED"),
                new Case(id, "{\"decision\":\"discarded\",\"label_slug\":\"reloj\"}", 400, "REVIEW_LABEL_NOT_ALLOWED"),
                new Case(id, "{\"decision\":\"accepted\",\"label_slug\":\"relojes\"}", 400, "REVIEW_CATEGORY_NOT_FOUND"),
                new Case(id, "{\"decision\":\"maybe\",\"label_slug\":\"reloj\"}", 400, "INVALID_REVIEW_DECISION"),
                new Case(withoutPhoto, "{\"decision\":\"accepted\",\"label_slug\":\"reloj\"}", 404, null))) {
            var result = mockMvc.perform(put("/api/v1/admin/recognition/" + c.target() + "/review")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(c.json()))
                    .andExpect(status().is(c.status()));
            if (c.code() != null) result.andExpect(jsonPath("$.errorCode").value(c.code()));
        }
        mockMvc.perform(put("/api/v1/admin/recognition/" + id + "/review")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"discarded\",\"note\":\"sale una persona\"}"))
                .andExpect(status().isOk());
    }
}
