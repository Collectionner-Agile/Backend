package pe.collectioneer.identity.interfaces.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import pe.collectioneer.identity.application.dto.LoginRequest;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class AuthControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("POST /register-user registers a new user and returns 201 with JWT")
    void shouldRegisterUser() throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(
                "diego_collector",
                "diego@collectioneer.pe",
                "Password123!",
                "Diego Soto"
        );

        mockMvc.perform(post("/register-user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.user.username").value("diego_collector"))
                .andExpect(jsonPath("$.user.email").value("diego@collectioneer.pe"))
                .andExpect(jsonPath("$.user.name").value("Diego Soto"));
    }

    @Test
    @DisplayName("POST /login authenticates user and returns 200 with JWT")
    void shouldLoginSuccessfully() throws Exception {
        RegisterUserRequest register = new RegisterUserRequest(
                "antiques_lover",
                "antiques@collectioneer.pe",
                "SecurePass123!",
                "Antiques Lover"
        );

        mockMvc.perform(post("/register-user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(register)))
                .andExpect(status().isCreated());

        LoginRequest login = new LoginRequest("antiques_lover", "SecurePass123!");

        mockMvc.perform(post("/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(login)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.username").value("antiques_lover"))
                .andExpect(jsonPath("$.email").value("antiques@collectioneer.pe"));
    }

    @Test
    @DisplayName("POST /login with bad credentials returns 401 and RFC 9457 ProblemDetail")
    void shouldReturn401ProblemDetailOnBadCredentials() throws Exception {
        LoginRequest badLogin = new LoginRequest("non_existent_user", "wrong_pass");

        mockMvc.perform(post("/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badLogin)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Authentication Failed"))
                .andExpect(jsonPath("$.errorCode").value("AUTHENTICATION_FAILED"));
    }

    @Test
    @DisplayName("Canonical logout revokes bearer token and prevents reuse")
    void shouldRevokeTokenAfterLogout() throws Exception {
        RegisterUserRequest register = new RegisterUserRequest(
                "logout_tester", "logout@example.pe", "SecurePass123!", "Logout Tester");
        String registered = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(register)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(registered).get("token").asText();

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasLocalPassword").value(true));

        mockMvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Account deletion requires current password and revokes active token")
    void shouldRequirePasswordAndRevokeTokenWhenDeletingAccount() throws Exception {
        RegisterUserRequest register = new RegisterUserRequest(
                "delete_tester", "delete@example.pe", "SecurePass123!", "Delete Tester");
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(register)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(response).path("token").asText();

        mockMvc.perform(post("/api/v1/auth/delete-account")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new pe.collectioneer.identity.application.dto.DeleteAccountRequest("WrongPass123!"))))
                // A wrong confirmation password is a mistake in the form, not the end of the session:
                // a 401 here makes the app sign the person out.
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CURRENT_PASSWORD_INCORRECT"));

        mockMvc.perform(post("/api/v1/auth/delete-account")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new pe.collectioneer.identity.application.dto.DeleteAccountRequest("SecurePass123!"))))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Public user profile does not expose private email address")
    void shouldNotExposeEmailOnPublicUserProfile() throws Exception {
        RegisterUserRequest register = new RegisterUserRequest(
                "public_profile", "private@example.pe", "SecurePass123!", "Public Profile");
        String payload = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(register)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long id = objectMapper.readTree(payload).path("user").path("id").asLong();

        mockMvc.perform(get("/api/v1/users/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("public_profile"))
                .andExpect(jsonPath("$.email").doesNotExist());
    }

    @Test
    @DisplayName("POST /register-user with invalid data returns 400 and RFC 9457 validation errors")
    void shouldReturn400ProblemDetailOnValidationErrors() throws Exception {
        RegisterUserRequest invalid = new RegisterUserRequest(
                "", // Blank username
                "not-an-email", // Bad email
                "123", // Short password
                "" // Blank name
        );

        mockMvc.perform(post("/register-user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Validation Failed"))
                .andExpect(jsonPath("$.validationErrors").isArray())
                .andExpect(jsonPath("$.validationErrors", hasSize(greaterThanOrEqualTo(1))));
    }

    @Test
    @DisplayName("GET /user/{id} returns profile of existing user")
    void shouldGetUserProfile() throws Exception {
        RegisterUserRequest register = new RegisterUserRequest(
                "profile_tester",
                "profile@collectioneer.pe",
                "Password123!",
                "Profile Tester"
        );

        String responseJson = mockMvc.perform(post("/register-user")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(register)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        long userId = objectMapper.readTree(responseJson).get("user").get("id").asLong();

        mockMvc.perform(get("/user/" + userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId))
                .andExpect(jsonPath("$.username").value("profile_tester"))
                .andExpect(jsonPath("$.name").value("Profile Tester"));
    }
}
