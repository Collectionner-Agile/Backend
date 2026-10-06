package pe.collectioneer.identity.interfaces.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import pe.collectioneer.identity.infrastructure.oauth.OAuthAccountService;
import pe.collectioneer.identity.infrastructure.oauth.OAuthTicketService;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class OAuthFlowIntegrationTest {
    @Autowired OAuthAccountService accounts;
    @Autowired OAuthTicketService tickets;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    @Test
    void createsExternalAccountWithoutPasswordAndResolvesByStableSubject() {
        var first = accounts.resolveOrCreate("google", "stable-google-sub-1", "oauth1@example.com",
                true, "OAuth Example", null);
        assertNull(first.getPasswordHash());
        var repeat = accounts.resolveOrCreate("google", "stable-google-sub-1", "changed@example.com",
                false, "Changed", null);
        assertEquals(first.getId(), repeat.getId());
        assertEquals("oauth1@example.com", repeat.getEmail());
    }

    @Test
    void rejectsUnverifiedEmailAndImplicitEmailLinking() {
        assertThrows(BadCredentialsException.class, () -> accounts.resolveOrCreate(
                "google", "unverified-sub", "unverified@example.com", false, "Example", null));
        accounts.resolveOrCreate("google", "first-sub", "shared@example.com", true, "Example", null);
        assertThrows(BadCredentialsException.class, () -> accounts.resolveOrCreate(
                "github", "second-sub", "shared@example.com", true, "Example", null));
    }

    @Test
    void ticketIsSingleUseAndEndpointReturnsJwt() throws Exception {
        var user = accounts.resolveOrCreate("github", "github-id-123", "github@example.com",
                true, "GitHub User", null);
        String ticket = tickets.issue(user.getId());
        String exchangeResponse = mvc.perform(post("/api/v1/auth/oauth/exchange")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ticket\":\"" + ticket + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.email").value("github@example.com"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();
        String jwt = json.readTree(exchangeResponse).path("token").asText();
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasLocalPassword").value(false));
        mvc.perform(get("/api/v1/users/{id}", user.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasLocalPassword").doesNotExist());
        mvc.perform(post("/api/v1/auth/oauth/exchange")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ticket\":\"" + ticket + "\"}"))
                .andExpect(status().isUnauthorized());
    }
}
