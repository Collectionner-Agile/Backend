package pe.collectioneer.recognition.interfaces.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;
import pe.collectioneer.recognition.domain.model.ConditionOpinion;
import pe.collectioneer.recognition.domain.repository.ConditionModelPort;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

/**
 * HU11 through a real server with the upload limits that ship (src/test/resources replaces
 * application.yml): MockMvc never applies them.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "auctions.settlement.enabled=false")
@DirtiesContext
class ConditionUploadLimitsTest {

    @DynamicPropertySource
    static void shippedUploadLimits(DynamicPropertyRegistry registry) {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new FileSystemResource("src/main/resources/application.yml"));
        Properties shipped = yaml.getObject();
        for (String key : new String[]{"spring.servlet.multipart.max-file-size",
                "spring.servlet.multipart.max-request-size"}) {
            String value = shipped.getProperty(key);
            registry.add(key, () -> value);
        }
    }

    @LocalServerPort private int port;
    @Autowired private ObjectMapper objectMapper;
    @MockitoBean private ConditionModelPort conditionModel;

    @Test
    @DisplayName("HU11: five photos of the largest allowed size fit in one request")
    void fiveLargestPhotos() throws Exception {
        when(conditionModel.isConfigured()).thenReturn(true);
        when(conditionModel.assess(anyList(), any())).thenReturn(new ConditionOpinion("10", null, "gemini-test"));
        RestClient client = RestClient.create("http://localhost:" + port);
        String token = objectMapper.readTree(client.post().uri("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .body(objectMapper.writeValueAsString(
                        new RegisterUserRequest("heavy", "heavy@collectioneer.pe", "Password123!", "Heavy")))
                .retrieve().body(String.class)).get("token").asText();

        byte[] photo = new byte[5 * 1024 * 1024];
        System.arraycopy(new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1},
                0, photo, 0, 12);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        for (int i = 0; i < 5; i++) {
            String name = "photo" + i + ".jpg";
            form.add("images", new ByteArrayResource(photo) {
                @Override
                public String getFilename() {
                    return name;
                }
            });
        }

        var response = client.post().uri("/api/v1/recognition/condition")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(form)
                .retrieve().toEntity(String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(objectMapper.readTree(response.getBody()).get("score").asInt()).isEqualTo(10);
    }
}
