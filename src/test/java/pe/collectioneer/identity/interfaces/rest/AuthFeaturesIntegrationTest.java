package pe.collectioneer.identity.interfaces.rest;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Clients ask, without signing in, which account features this server can complete. */
@SpringBootTest(properties = "mail.provider=none")
@AutoConfigureMockMvc
class AuthFeaturesIntegrationTest {
    @Autowired MockMvc mvc;

    @Test
    void passwordRecoveryIsNotOfferedWhileNoMailLeavesTheServer() throws Exception {
        mvc.perform(get("/api/v1/auth/features"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passwordRecovery").value(false));
    }
}
