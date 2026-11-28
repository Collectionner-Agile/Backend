package pe.collectioneer.identity.interfaces.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** How many tries the public account routes allow. Every test uses its own client addresses. */
@SpringBootTest(properties = {
        "auth.rate-limit.login.per-client=6",
        "auth.rate-limit.login.per-client-account=3",
        "auth.rate-limit.login.per-account=5",
        "auth.rate-limit.register.per-client=3",
        "auth.rate-limit.forgot-password.per-client=4",
        "auth.rate-limit.forgot-password.per-email=2",
        "auth.rate-limit.reset-password.per-client=3"
})
@AutoConfigureMockMvc
class AuthRateLimitIntegrationTest {

    private static final String PASSWORD = "SecurePass123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("Repeated wrong passwords stop that client on that account, without locking out its owner")
    void wrongPasswordsStopTheClientButNotTheOwner() throws Exception {
        register("10.1.0.1", "guessed_account").andExpect(status().isCreated());
        for (int attempt = 0; attempt < 3; attempt++) {
            login("10.1.0.2", "guessed_account", "wrong-password").andExpect(status().isUnauthorized());
        }

        login("10.1.0.2", "guessed_account", PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_EXCEEDED"));
        // Writing the name another way is still the same account.
        login("10.1.0.2", "  Guessed_Account ", PASSWORD).andExpect(status().isTooManyRequests());
        login("10.1.0.3", "guessed_account", PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Guesses spread over many clients still run out for one account")
    void oneAccountHasABudgetAcrossClients() throws Exception {
        register("10.2.0.1", "spread_account").andExpect(status().isCreated());
        for (int client = 0; client < 5; client++) {
            login("10.2.1." + client, "spread_account", "wrong-password").andExpect(status().isUnauthorized());
        }

        login("10.2.1.99", "spread_account", "wrong-password").andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("One client trying many accounts runs out, also through the legacy route")
    void oneClientHasABudgetAcrossAccounts() throws Exception {
        for (int account = 0; account < 3; account++) {
            login("10.3.0.1", "nobody_" + account, "wrong-password").andExpect(status().isUnauthorized());
            attempt("10.3.0.1", "/login", Map.of("username", "legacy_" + account, "password", "wrong-password"))
                    .andExpect(status().isUnauthorized());
        }

        login("10.3.0.1", "nobody_else", "wrong-password").andExpect(status().isTooManyRequests());
        attempt("10.3.0.1", "/login", Map.of("username", "legacy_else", "password", "wrong-password"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("Signing in with the right password uses up nothing")
    void successfulLoginsDoNotCount() throws Exception {
        register("10.4.0.1", "frequent_user").andExpect(status().isCreated());

        for (int attempt = 0; attempt < 8; attempt++) {
            login("10.4.0.2", "frequent_user", PASSWORD).andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("One client can open only so many accounts, on both routes together")
    void registrationsAreLimitedPerClient() throws Exception {
        register("10.5.0.1", "signup_one").andExpect(status().isCreated());
        register("10.5.0.1", "signup_two").andExpect(status().isCreated());
        attempt("10.5.0.1", "/register-user", registration("signup_three")).andExpect(status().isCreated());

        register("10.5.0.1", "signup_four").andExpect(status().isTooManyRequests());
        attempt("10.5.0.1", "/register-user", registration("signup_five")).andExpect(status().isTooManyRequests());
        register("10.5.0.2", "signup_six").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Recovery e-mails to one address are limited, whoever asks")
    void recoveryRequestsAreLimitedPerAddress() throws Exception {
        forgot("10.6.0.1", "/api/v1/auth/forgot-password", "flooded@example.pe").andExpect(status().isOk());
        forgot("10.6.0.2", "/forgot-password", "Flooded@example.pe").andExpect(status().isOk());

        forgot("10.6.0.3", "/api/v1/auth/forgot-password", "flooded@example.pe")
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("One client can ask for only so many recovery e-mails")
    void recoveryRequestsAreLimitedPerClient() throws Exception {
        for (int address = 0; address < 4; address++) {
            forgot("10.7.0.1", "/api/v1/auth/forgot-password", "person" + address + "@example.pe")
                    .andExpect(status().isOk());
        }

        forgot("10.7.0.1", "/forgot-password", "person9@example.pe").andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("Recovery codes cannot be tried without end, on either route")
    void resetAttemptsAreLimitedPerClient() throws Exception {
        register("10.8.0.1", "reset_target").andExpect(status().isCreated());
        Map<String, String> guess = Map.of(
                "username", "reset_target", "newPassword", "OtherPass456!", "recoveryToken", "not-the-code");
        for (int attempt = 0; attempt < 2; attempt++) {
            attempt("10.8.0.2", "/api/v1/auth/reset-password", guess).andExpect(status().isBadRequest());
        }
        attempt("10.8.0.2", "/change-password", guess).andExpect(status().isBadRequest());

        attempt("10.8.0.2", "/api/v1/auth/reset-password", guess).andExpect(status().isTooManyRequests());
        attempt("10.8.0.2", "/change-password", guess).andExpect(status().isTooManyRequests());
    }

    private ResultActions register(String client, String username) throws Exception {
        return attempt(client, "/api/v1/auth/register", registration(username));
    }

    private Map<String, String> registration(String username) {
        return Map.of("username", username, "email", username + "@example.pe",
                "password", PASSWORD, "name", "Limit Tester");
    }

    private ResultActions login(String client, String username, String password) throws Exception {
        return attempt(client, "/api/v1/auth/login", Map.of("username", username, "password", password));
    }

    private ResultActions forgot(String client, String route, String email) throws Exception {
        return attempt(client, route, Map.of("email", email));
    }

    private ResultActions attempt(String client, String route, Map<String, String> body) throws Exception {
        return mockMvc.perform(post(route)
                .with(request -> {
                    request.setRemoteAddr(client);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)));
    }
}
