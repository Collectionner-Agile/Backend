package pe.collectioneer.recognition.infrastructure.gemini;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import pe.collectioneer.recognition.domain.model.EmbeddingSpace;
import pe.collectioneer.recognition.domain.repository.ImageEmbeddingPort;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Image embeddings from the Gemini API ({@code models/<model>:embedContent}, default
 * {@code gemini-embedding-2}, a multimodal model). Same key and data processor as the vision
 * call, so enabling it sends no photo to a new party. One attempt only: at scan time a slow
 * answer is dropped (text match only) and the indexer has its own retries.
 */
public class GeminiImageEmbeddingAdapter implements ImageEmbeddingPort {

    private static final Logger log = LoggerFactory.getLogger(GeminiImageEmbeddingAdapter.class);
    /** The model documentation lists PNG and JPEG for images. */
    private static final Set<String> SUPPORTED = Set.of("image/jpeg", "image/png");

    private final RestClient restClient;
    private final String apiKey;
    private final String model;

    public GeminiImageEmbeddingAdapter(RestClient restClient, String apiKey, String model) {
        this.restClient = restClient;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        if (model == null || !model.matches("[a-z0-9.\\-]+")) {
            throw new IllegalStateException("recognition.embeddings.model must be a Gemini model id");
        }
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isEmpty();
    }

    @Override
    public String modelName() {
        return model;
    }

    @Override
    public String provider() {
        return "gemini";
    }

    @Override
    public boolean supports(String mimeType) {
        return mimeType != null && SUPPORTED.contains(mimeType);
    }

    @Override
    public float[] embed(byte[] image, String mimeType) {
        if (!isConfigured()) {
            throw new ServiceUnavailableException("Los embeddings de imagen no están configurados.", "AI_EMBEDDINGS_NOT_CONFIGURED");
        }
        if (!supports(mimeType)) {
            throw new IllegalArgumentException("unsupported image type " + mimeType);
        }
        Map<String, Object> body = Map.of(
                "content", Map.of("parts", List.of(Map.of("inline_data", Map.of(
                        "mime_type", mimeType,
                        "data", Base64.getEncoder().encodeToString(image))))),
                "output_dimensionality", EmbeddingSpace.DIMENSIONS);
        JsonNode response;
        try {
            response = restClient.post()
                    .uri("/v1beta/models/{model}:embedContent", model)
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException ex) {
            log.warn("Gemini embedContent failed with HTTP {}", ex.getStatusCode().value());
            throw new ServiceUnavailableException("El servicio de embeddings no respondió correctamente.",
                    ex.getStatusCode().value() == 429 ? "AI_EMBEDDINGS_RATE_LIMITED" : "AI_EMBEDDINGS_FAILED");
        } catch (ResourceAccessException ex) {
            log.warn("Gemini embedContent unreachable: {}", ex.getClass().getSimpleName());
            throw new ServiceUnavailableException("El servicio de embeddings no respondió a tiempo.", "AI_EMBEDDINGS_TIMEOUT");
        }
        return vector(response);
    }

    /**
     * Accepts {@code embedding.values} and {@code embeddings[0].values} (the documentation shows
     * both). A longer vector is cut to the stored size and re-normalised, which is how
     * Matryoshka-trained models such as this one are meant to be shortened.
     */
    static float[] vector(JsonNode response) {
        JsonNode values = response == null ? null : response.path("embedding").path("values");
        if (values == null || !values.isArray()) values = response == null ? null : response.path("embeddings").path(0).path("values");
        if (values == null || !values.isArray() || values.size() < EmbeddingSpace.DIMENSIONS) {
            throw new ServiceUnavailableException("El servicio de embeddings devolvió una respuesta inesperada.", "AI_EMBEDDINGS_BAD_RESPONSE");
        }
        float[] vector = new float[EmbeddingSpace.DIMENSIONS];
        for (int i = 0; i < vector.length; i++) {
            JsonNode value = values.get(i);
            if (!value.isNumber() || !Double.isFinite(value.asDouble())) {
                throw new ServiceUnavailableException("El servicio de embeddings devolvió una respuesta inesperada.", "AI_EMBEDDINGS_BAD_RESPONSE");
            }
            vector[i] = (float) value.asDouble();
        }
        return values.size() == EmbeddingSpace.DIMENSIONS ? vector : normalize(vector);
    }

    static float[] normalize(float[] vector) {
        double norm = 0;
        for (float value : vector) norm += (double) value * value;
        norm = Math.sqrt(norm);
        if (norm == 0) {
            throw new ServiceUnavailableException("El servicio de embeddings devolvió un vector vacío.", "AI_EMBEDDINGS_BAD_RESPONSE");
        }
        for (int i = 0; i < vector.length; i++) vector[i] = (float) (vector[i] / norm);
        return vector;
    }
}
