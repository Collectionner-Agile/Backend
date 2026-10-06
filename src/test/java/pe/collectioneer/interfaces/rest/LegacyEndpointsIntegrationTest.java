package pe.collectioneer.interfaces.rest;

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
import pe.collectioneer.community.application.dto.CreateCommunityRequest;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;
import pe.collectioneer.social.application.dto.CreatePostRequest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class LegacyEndpointsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("Verify compatibility of all legacy GET endpoints consumed by Next.js")
    void shouldSupportLegacyGetEndpoints() throws Exception {
        // GET /collectibles
        mockMvc.perform(get("/collectibles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        // GET /auctions
        mockMvc.perform(get("/auctions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        // GET /communities
        mockMvc.perform(get("/communities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        // GET /search/communities?SearchTerm=test
        mockMvc.perform(get("/search/communities").param("SearchTerm", "test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    @DisplayName("Verify legacy community creation, feed, and post submission")
    void shouldSupportLegacyCommunityAndSocialFlow() throws Exception {
        // 1. Register a user
        RegisterUserRequest register = new RegisterUserRequest(
                "guild_master", "master@collectioneer.pe", "Password123!", "Guild Master"
        );
        String regResponse = mockMvc.perform(post("/register-user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(register)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String token = objectMapper.readTree(regResponse).get("token").asText();

        // 2. Legacy POST /new-community
        CreateCommunityRequest commReq = new CreateCommunityRequest(
                "Filatelia Clásica",
                "Comunidad dedicada al estudio de sellos postales raros y cartas prefilatélicas.",
                "https://images.com/stamps.jpg",
                null
        );
        String commResponse = mockMvc.perform(post("/new-community")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(commReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andReturn().getResponse().getContentAsString();

        long communityId = objectMapper.readTree(commResponse).get("id").asLong();

        // 3. Legacy GET /{communityId}/feed
        mockMvc.perform(get("/" + communityId + "/feed"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        // 4. Legacy POST /new-post
        CreatePostRequest postReq = new CreatePostRequest(
                "Primer hallazgo de sello 1857",
                "Comparto el hallazgo de este ejemplar extraordinario en un archivo familiar.",
                communityId,
                null
        );
        mockMvc.perform(post("/new-post")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(postReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Primer hallazgo de sello 1857"))
                .andExpect(jsonPath("$.authorName").value("guild_master"));

        // 5. Feed now contains the post
        mockMvc.perform(get("/" + communityId + "/feed"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].title").value("Primer hallazgo de sello 1857"));
    }
}
