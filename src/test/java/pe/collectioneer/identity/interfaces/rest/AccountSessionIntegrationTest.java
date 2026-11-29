package pe.collectioneer.identity.interfaces.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.PasswordResetRequested;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What a session (bearer token) stays valid for. */
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
class AccountSessionIntegrationTest {

    private static final String PASSWORD = "SecurePass123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ApplicationEvents events;

    @Autowired
    private UserRepositoryPort users;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("A session of a deleted account does not become the next account with the same name")
    void deletedAccountSessionDoesNotPassToTheNextOwnerOfTheName() throws Exception {
        String oldSession = register("reused_name", "first@example.pe");
        // This route deletes the account without revoking the token it was called with.
        mockMvc.perform(delete("/api/v1/users/me")
                        .header("Authorization", "Bearer " + oldSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("currentPassword", PASSWORD))))
                .andExpect(status().isNoContent());

        String newSession = register("reused_name", "second@example.pe");

        me(oldSession).andExpect(status().isUnauthorized());
        me(newSession).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Changing the password ends every session; signing in again works")
    void passwordChangeEndsEverySession() throws Exception {
        String onThisPhone = register("changes_password", "changes@example.pe");
        String elsewhere = login("changes_password", PASSWORD);

        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header("Authorization", "Bearer " + onThisPhone)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("currentPassword", PASSWORD, "newPassword", "OtherPass456!"))))
                .andExpect(status().isNoContent());

        me(onThisPhone).andExpect(status().isUnauthorized());
        me(elsewhere).andExpect(status().isUnauthorized());
        me(login("changes_password", "OtherPass456!")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("A wrong current password is refused without ending the session")
    void wrongCurrentPasswordKeepsTheSession() throws Exception {
        String session = register("mistypes_password", "mistypes@example.pe");

        mockMvc.perform(post("/api/v1/auth/change-password")
                        .header("Authorization", "Bearer " + session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("currentPassword", "NotThatOne123!", "newPassword", "OtherPass456!"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("CURRENT_PASSWORD_INCORRECT")));

        me(session).andExpect(status().isOk());
        me(login("mistypes_password", PASSWORD)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Resetting a forgotten password ends the sessions opened with the old one")
    void passwordResetEndsEverySession() throws Exception {
        String stolen = register("resets_password", "resets@example.pe");
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("email", "resets@example.pe"))))
                .andExpect(status().isOk());
        String recoveryToken = events.stream(PasswordResetRequested.class).findFirst().orElseThrow().token();

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "resets_password",
                                "newPassword", "OtherPass456!", "recoveryToken", recoveryToken))))
                .andExpect(status().isOk());

        me(stolen).andExpect(status().isUnauthorized());
        me(login("resets_password", "OtherPass456!")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("A profile save that started before a password change does not undo it")
    void profileSaveInFlightDoesNotUndoPasswordChange() throws Exception {
        String session = register("saves_while_changing", "inflight@example.pe");
        Long id = users.findByUsername("saves_while_changing").orElseThrow().getId();
        TransactionTemplate profileSave = new TransactionTemplate(transactionManager);
        TransactionTemplate passwordChange = new TransactionTemplate(transactionManager);
        passwordChange.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        profileSave.executeWithoutResult(outer -> {
            UserAccount loadedBefore = users.findById(id).orElseThrow();
            passwordChange.executeWithoutResult(inner -> {
                UserAccount current = users.findById(id).orElseThrow();
                current.updatePassword("hash-of-the-new-password");
                users.save(current);
            });
            loadedBefore.updateProfile("Renamed", null, null, null);
            users.save(loadedBefore);
        });

        UserAccount saved = users.findById(id).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Renamed");
        assertThat(saved.getPasswordHash()).isEqualTo("hash-of-the-new-password");
        me(session).andExpect(status().isUnauthorized());
    }

    private String login(String username, String password) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    private String register(String username, String email) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "email", email,
                                "password", PASSWORD, "name", "Session Tester"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    private ResultActions me(String token) throws Exception {
        return mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token));
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
