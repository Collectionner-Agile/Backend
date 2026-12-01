package pe.collectioneer.shared.infrastructure.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The published web app lives on GitHub Pages: a browser only lets it call an allowed origin. */
@SpringBootTest(properties = "cors.allowed-origins=https://collectionner-agile.github.io")
@AutoConfigureMockMvc
class WebAppCorsIntegrationTest {
    private static final String WEB_APP = "https://collectionner-agile.github.io";

    @Autowired MockMvc mvc;

    @Test
    @DisplayName("The web app's origin may send a signed-in request")
    void preflightFromTheWebApp() throws Exception {
        mvc.perform(options("/api/v1/collectibles")
                        .header("Origin", WEB_APP)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", WEB_APP));
    }

    @Test
    @DisplayName("The web app may send the retry key of the AI calls")
    void preflightWithTheRetryKey() throws Exception {
        mvc.perform(options("/api/v1/recognition/condition")
                        .header("Origin", WEB_APP)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,content-type,idempotency-key"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", WEB_APP))
                .andExpect(header().string("Access-Control-Allow-Headers",
                        org.hamcrest.Matchers.containsStringIgnoringCase("idempotency-key")));
    }

    @Test
    @DisplayName("Another site on the same host service is refused")
    void preflightFromAnotherSite() throws Exception {
        mvc.perform(options("/api/v1/collectibles")
                        .header("Origin", "https://someone-else.github.io")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("A server started without CORS settings allows the web app")
    void shippedDefaultsNameTheWebApp() throws Exception {
        String shipped = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Path.of("src/main/resources/application.yml")), StandardCharsets.UTF_8);
        assertThat(shipped.lines().filter(line -> line.contains("allowed-origins:")))
                .singleElement().asString().contains("CORS_ALLOWED_ORIGINS", WEB_APP + "}");
    }
}
