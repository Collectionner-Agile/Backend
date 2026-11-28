package pe.collectioneer.identity.interfaces.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;

import java.util.Map;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** New passwords have at least 8 characters; older, shorter ones keep working. */
@SpringBootTest
@AutoConfigureMockMvc
class PasswordLengthIntegrationTest {

    private static final String SEVEN = "Abc123!";
    private static final String EIGHT = "Abc1234!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepositoryPort users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("Registration asks for 8 characters")
    void registration() throws Exception {
        refused(register("short_signup", SEVEN), "password");
        register("exact_signup", EIGHT).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Changing and resetting the password ask for 8 characters")
    void changeAndReset() throws Exception {
        String body = register("length_changes", EIGHT).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(body).get("token").asText();

        refused(mockMvc.perform(post("/api/v1/auth/change-password")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        Map.of("currentPassword", EIGHT, "newPassword", SEVEN)))), "newPassword");
        refused(send("/api/v1/auth/reset-password", Map.of(
                "username", "length_changes", "newPassword", SEVEN, "recoveryToken", "any")), "newPassword");
        refused(send("/change-password", Map.of(
                "username", "length_changes", "newPassword", SEVEN, "recoveryToken", "any")), "newPassword");
    }

    @Test
    @DisplayName("An account whose password is shorter, from before the rule, still signs in")
    void olderShortPasswordsStillSignIn() throws Exception {
        users.save(UserAccount.createNew(
                "older_account", "older@example.pe", passwordEncoder.encode("Abc12!"), "Older Account"));

        send("/api/v1/auth/login", Map.of("username", "older_account", "password", "Abc12!"))
                .andExpect(status().isOk());
    }

    private ResultActions register(String username, String password) throws Exception {
        return send("/api/v1/auth/register", Map.of("username", username, "email", username + "@example.pe",
                "password", password, "name", "Length Tester"));
    }

    private ResultActions send(String route, Map<String, String> body) throws Exception {
        return mockMvc.perform(post(route)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }

    private void refused(ResultActions result, String field) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors[*].field", hasItem(field)));
    }
}
