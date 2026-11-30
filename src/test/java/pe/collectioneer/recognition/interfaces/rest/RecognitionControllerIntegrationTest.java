package pe.collectioneer.recognition.interfaces.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;
import pe.collectioneer.recognition.domain.model.VisualIdentification;
import pe.collectioneer.recognition.domain.repository.VisionModelPort;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "recognition.rate-limit.max-requests=3")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class RecognitionControllerIntegrationTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private VisionModelPort visionModel;

    private String token;

    @BeforeEach
    void setUp() throws Exception {
        when(visionModel.isConfigured()).thenReturn(true);
        when(visionModel.modelName()).thenReturn("gemini-test");
        RegisterUserRequest request = new RegisterUserRequest("scanner", "scanner@collectioneer.pe", "Password123!", "Scanner");
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        token = objectMapper.readTree(response).get("token").asText();
    }

    private MockMultipartFile image(byte[] bytes) {
        return new MockMultipartFile("image", "photo.jpg", "image/jpeg", bytes);
    }

    private static VisualIdentification identified(String name) {
        return new VisualIdentification(true, true, name, "watch", "Relojes", "Omega", null,
                List.of("OMEGA"), List.of(), 0.9, List.of(), List.of("omega"), true, "gemini-test");
    }

    @Test
    @DisplayName("Status endpoint is public and reports configuration")
    void statusIsPublic() throws Exception {
        mockMvc.perform(get("/api/v1/recognition/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.model").value("gemini-test"));
    }

    @Test
    @DisplayName("Analysis requires authentication")
    void requiresAuthentication() throws Exception {
        mockMvc.perform(multipart("/api/v1/recognition/analyze").file(image(JPEG)))
                .andExpect(status().isUnauthorized());
        verify(visionModel, never()).identify(any(), any(), anyList(), any());
    }

    @Test
    @DisplayName("Non-image content is rejected by magic bytes even when declared as JPEG")
    void rejectsFakeImage() throws Exception {
        mockMvc.perform(multipart("/api/v1/recognition/analyze").file(image("<svg/> pretending".getBytes()))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_IMAGE_TYPE"));
        verify(visionModel, never()).identify(any(), any(), anyList(), any());
    }

    @Test
    @DisplayName("Oversized images are rejected with 413")
    void rejectsLargeImage() throws Exception {
        byte[] large = new byte[5 * 1024 * 1024 + 10];
        System.arraycopy(JPEG, 0, large, 0, JPEG.length);
        mockMvc.perform(multipart("/api/v1/recognition/analyze").file(image(large))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isPayloadTooLarge());
    }

    @Test
    @DisplayName("Missing server key yields 503 AI_NOT_CONFIGURED")
    void notConfigured() throws Exception {
        when(visionModel.isConfigured()).thenReturn(false);
        mockMvc.perform(multipart("/api/v1/recognition/analyze").file(image(JPEG))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("AI_NOT_CONFIGURED"));
    }

    @Test
    @DisplayName("Recognised object is matched against the real catalogue")
    void matchesCatalogue() throws Exception {
        mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Omega Speedmaster Professional\",\"description\":\"Cronografo manual\",\"communityId\":1,\"value\":5000,\"category\":\"Relojes\"}"))
                .andExpect(status().isCreated());
        when(visionModel.identify(any(), eq("image/jpeg"), anyList(), any())).thenReturn(identified("Omega Speedmaster Professional"));

        mockMvc.perform(multipart("/api/v1/recognition/analyze").file(image(JPEG))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "en"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.detected").value(true))
                .andExpect(jsonPath("$.product_name").value("Omega Speedmaster Professional"))
                .andExpect(jsonPath("$.catalog_match.name").value("Omega Speedmaster Professional"))
                .andExpect(jsonPath("$.purchase_status").value("unavailable"))
                .andExpect(jsonPath("$.suggested_action").value("view_record"))
                .andExpect(jsonPath("$.reason_code").value("OWN_NOT_OFFERED"))
                .andExpect(jsonPath("$.catalog_match.owned_by_me").value(true))
                .andExpect(jsonPath("$.reason").value(
                        "This is your object and you are not offering it. From its page you can sell it or auction it."));
    }

    @Test
    @DisplayName("The model is told the language the app is in")
    void modelGetsTheAppLanguage() throws Exception {
        when(visionModel.identify(any(), eq("image/jpeg"), anyList(), any())).thenReturn(identified("Something"));

        mockMvc.perform(multipart("/api/v1/recognition/analyze").file(image(JPEG))
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "en")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        verify(visionModel).identify(any(), eq("image/jpeg"), anyList(),
                org.mockito.ArgumentMatchers.argThat(locale -> locale != null && "en".equals(locale.getLanguage())));
    }

    @Test
    @DisplayName("Scanning someone else's piece on sale says where to buy it and for how much")
    void pieceOnSale() throws Exception {
        String piece = mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Omega Speedmaster Professional\",\"description\":\"Cronografo manual\",\"communityId\":1,\"value\":5000,\"category\":\"Relojes\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long pieceId = objectMapper.readTree(piece).get("id").asLong();
        String sale = mockMvc.perform(post("/api/v1/sales")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"collectibleId\":" + pieceId + ",\"price\":4200}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long saleId = objectMapper.readTree(sale).get("id").asLong();
        String visitor = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterUserRequest("visitor", "visitor@collectioneer.pe", "Password123!", "Visitor"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        when(visionModel.identify(any(), eq("image/jpeg"), anyList(), any())).thenReturn(identified("Omega Speedmaster Professional"));

        mockMvc.perform(multipart("/api/v1/recognition/analyze").file(image(JPEG))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + objectMapper.readTree(visitor).get("token").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purchase_status").value("available"))
                .andExpect(jsonPath("$.reason_code").value("ON_SALE"))
                .andExpect(jsonPath("$.catalog_match.sale_id").value(saleId))
                .andExpect(jsonPath("$.catalog_match.sale_status").value("active"))
                .andExpect(jsonPath("$.catalog_match.sale_price").value(4200.0))
                .andExpect(jsonPath("$.catalog_match.owned_by_me").value(false));
    }

    @Test
    @DisplayName("Unknown object is reported as not in catalogue")
    void notInCatalogue() throws Exception {
        when(visionModel.identify(any(), any(), anyList(), any())).thenReturn(identified("Patek Calatrava 1932"));
        mockMvc.perform(multipart("/api/v1/recognition/analyze").file(image(JPEG))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purchase_status").value("not_in_catalog"))
                .andExpect(jsonPath("$.catalog_match").doesNotExist());
    }

    @Test
    @DisplayName("Same Idempotency-Key returns the cached result without a second paid call")
    void idempotentRetries() throws Exception {
        when(visionModel.identify(any(), any(), anyList(), any())).thenReturn(identified("Something"));
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(multipart("/api/v1/recognition/analyze").file(image(JPEG))
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .header("Idempotency-Key", "scan-0001-abcdef"))
                    .andExpect(status().isOk());
        }
        verify(visionModel, times(1)).identify(any(), any(), anyList(), any());
    }

    @Test
    @DisplayName("Per-user rate limit returns 429 with Retry-After; provider failures do not consume quota")
    void rateLimited() throws Exception {
        when(visionModel.identify(any(), any(), anyList(), any()))
                .thenThrow(new ServiceUnavailableException("busy", "AI_PROVIDER_BUSY"))
                .thenReturn(identified("Something"));
        mockMvc.perform(multipart("/api/v1/recognition/analyze").file(image(JPEG))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("AI_PROVIDER_BUSY"));
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(multipart("/api/v1/recognition/analyze").file(image(JPEG))
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(multipart("/api/v1/recognition/analyze").file(image(JPEG))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_EXCEEDED"));
    }
}
