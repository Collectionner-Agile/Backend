package pe.collectioneer.catalog.interfaces.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import pe.collectioneer.catalog.application.dto.CreateCollectibleRequest;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class SecurityAndCatalogIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("GET /api/v1/collectibles is publicly accessible without token")
    void shouldAllowPublicAccessToCatalog() throws Exception {
        mockMvc.perform(get("/api/v1/collectibles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    @DisplayName("POST /api/v1/collectibles without JWT token returns 401")
    void shouldRejectUnauthenticatedCollectibleCreation() throws Exception {
        CreateCollectibleRequest request = new CreateCollectibleRequest(
                1L, "Reloj de Bolsillo Suizo", "Reloj de plata 1890",
                1L, new BigDecimal("1200.00"), "Relojes", 1890, null
        );

        mockMvc.perform(post("/api/v1/collectibles")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/v1/collectibles with valid JWT creates item and returns 201")
    void shouldCreateCollectibleWhenAuthenticated() throws Exception {
        // 1. Register user to get JWT token
        RegisterUserRequest register = new RegisterUserRequest(
                "watch_collector", "watch@collectioneer.pe", "Password123!", "Watch Guy"
        );
        String regResponse = mockMvc.perform(post("/register-user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(register)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String token = objectMapper.readTree(regResponse).get("token").asText();

        // 2. Create collectible using Bearer token
        CreateCollectibleRequest request = new CreateCollectibleRequest(
                1L, "Reloj de Bolsillo Suizo Omega", "Reloj de plata 1890 con maquinaria intacta.",
                999L, // Spoofed ID - backend should override with authenticated user ID
                new BigDecimal("3500.00"), "Relojes", 1890, "https://images.com/omega.jpg"
        );

        String createResponse = mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Reloj de Bolsillo Suizo Omega"))
                .andExpect(jsonPath("$.ownerName").value("watch_collector"))
                .andReturn().getResponse().getContentAsString();

        long collectibleId = objectMapper.readTree(createResponse).get("id").asLong();

        // 3. Fetch newly created collectible publicly
        mockMvc.perform(get("/api/v1/collectibles/" + collectibleId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(collectibleId))
                .andExpect(jsonPath("$.name").value("Reloj de Bolsillo Suizo Omega"))
                .andExpect(jsonPath("$.value").value(3500.00));
    }

    @Test
    @DisplayName("GET /api/v1/collectibles/{id} returns 404 RFC 9457 ProblemDetail when not found")
    void shouldReturn404ProblemDetailForMissingCollectible() throws Exception {
        mockMvc.perform(get("/api/v1/collectibles/99999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Resource Not Found"))
                .andExpect(jsonPath("$.errorCode").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("Review author cannot be spoofed through reviewerId")
    void shouldRejectSpoofedReviewAuthor() throws Exception {
        String token = registerAndGetToken("review_guard", "review_guard@collectioneer.pe");
        mockMvc.perform(post("/api/v1/collectibles/1/reviews")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"collectibleId\":1,\"content\":\"Good item\",\"rating\":5,\"reviewerId\":999}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Review route and body must refer to same collectible")
    void shouldRejectReviewTargetMismatch() throws Exception {
        String token = registerAndGetToken("target_guard", "target_guard@collectioneer.pe");
        mockMvc.perform(post("/api/v1/collectibles/1/reviews")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"collectibleId\":2,\"content\":\"Good item\",\"rating\":5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("COLLECTIBLE_ID_MISMATCH"));
    }

    @Test
    @DisplayName("Media upload rejects active content even with owner token")
    void shouldRejectUnsafeMediaType() throws Exception {
        String token = registerAndGetToken("media_guard", "media_guard@collectioneer.pe");
        String collectible = mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Test object\",\"description\":\"Catalog test object\",\"communityId\":1,\"value\":10,\"category\":\"test\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(collectible).get("id").asLong();
        mockMvc.perform(post("/api/v1/media/upload")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mediaName\":\"unsafe.svg\",\"content\":\"PHN2Zz48L3N2Zz4=\",\"contentType\":\"image/svg+xml\",\"attachedToId\":" + id + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    private String registerAndGetToken(String username, String email) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(username, email, "Password123!", "Test User");
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("token").asText();
    }
}
