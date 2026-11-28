package pe.collectioneer.identity.interfaces.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import pe.collectioneer.identity.infrastructure.persistence.SpringDataUserRepository;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Anyone can register, so a signed-in user is not someone to show the server's internals to. */
@SpringBootTest(properties = "management.endpoints.web.exposure.include=health,info,metrics,prometheus")
@AutoConfigureMockMvc
class ActuatorAccessIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private SpringDataUserRepository users;

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/metrics", "/actuator/metrics/jvm.memory.used", "/actuator/prometheus",
            "/actuator"})
    void internalsAreForAdminsOnly(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(path).header("Authorization", "Bearer " + newUser()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("An admin reads the metrics")
    void anAdminReadsTheMetrics() throws Exception {
        String token = newUser();
        var account = users.findAll().stream()
                .filter(user -> user.getUsername().startsWith("actuator_"))
                .reduce((first, last) -> last).orElseThrow();
        account.setRole("ROLE_ADMIN");
        users.save(account);

        mockMvc.perform(get("/actuator/metrics").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/health", "/actuator/info"})
    void healthAndInfoStayPublic(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(status().isOk());
    }

    private String newUser() throws Exception {
        String username = "actuator_" + UUID.randomUUID().toString().substring(0, 8);
        String body = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username,
                                "email", username + "@example.pe",
                                "password", "SecurePass123!", "name", "Actuator Tester"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }
}
