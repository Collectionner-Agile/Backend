package pe.collectioneer.recognition.infrastructure.embedding;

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

import java.util.Set;

/**
 * Self-hosted image embeddings (ADR 0005, option B): any service that answers
 * {@code POST /embed} with the raw image as body and {@code {"model": "...", "vector": [...]}}.
 * ml/embedding_server.py implements it with an open SigLIP/CLIP checkpoint.
 *
 * <p>The answer must name the configured model: vectors of two models are not comparable, and a
 * silently swapped server would corrupt the index.
 */
public class HttpImageEmbeddingAdapter implements ImageEmbeddingPort {

    private static final Logger log = LoggerFactory.getLogger(HttpImageEmbeddingAdapter.class);
    private static final Set<String> SUPPORTED = Set.of("image/jpeg", "image/png", "image/webp");

    private final RestClient restClient;
    private final String token;
    private final String model;
    private final boolean configured;

    public HttpImageEmbeddingAdapter(RestClient restClient, String url, String token, String model) {
        this.restClient = restClient;
        this.token = token == null ? "" : token.trim();
        this.model = model;
        this.configured = url != null && !url.isBlank() && model != null && !model.isBlank();
    }

    @Override
    public boolean isConfigured() {
        return configured;
    }

    @Override
    public String modelName() {
        return model;
    }

    @Override
    public String provider() {
        return "http";
    }

    @Override
    public boolean supports(String mimeType) {
        return mimeType != null && SUPPORTED.contains(mimeType);
    }

    @Override
    public float[] embed(byte[] image, String mimeType) {
        if (!configured) {
            throw new ServiceUnavailableException("Los embeddings de imagen no están configurados.", "AI_EMBEDDINGS_NOT_CONFIGURED");
        }
        if (!supports(mimeType)) throw new IllegalArgumentException("unsupported image type " + mimeType);
        JsonNode response;
        try {
            RestClient.RequestBodySpec request = restClient.post()
                    .uri("/embed")
                    .contentType(MediaType.parseMediaType(mimeType))
                    .accept(MediaType.APPLICATION_JSON);
            if (!token.isEmpty()) request = request.header("Authorization", "Bearer " + token);
            response = request.body(image).retrieve().body(JsonNode.class);
        } catch (RestClientResponseException ex) {
            log.warn("Embedding service failed with HTTP {}", ex.getStatusCode().value());
            throw new ServiceUnavailableException("El servicio de embeddings no respondió correctamente.", "AI_EMBEDDINGS_FAILED");
        } catch (ResourceAccessException ex) {
            log.warn("Embedding service unreachable: {}", ex.getClass().getSimpleName());
            throw new ServiceUnavailableException("El servicio de embeddings no respondió a tiempo.", "AI_EMBEDDINGS_TIMEOUT");
        }
        return vector(response, model);
    }

    static float[] vector(JsonNode response, String expectedModel) {
        if (response == null || !expectedModel.equals(response.path("model").asText(null))) {
            throw new ServiceUnavailableException("El servicio de embeddings usa otro modelo.", "AI_EMBEDDINGS_MODEL_MISMATCH");
        }
        JsonNode values = response.path("vector");
        if (!values.isArray() || values.size() != EmbeddingSpace.DIMENSIONS) {
            throw new ServiceUnavailableException("El servicio de embeddings devolvió una respuesta inesperada.", "AI_EMBEDDINGS_BAD_RESPONSE");
        }
        float[] vector = new float[values.size()];
        for (int i = 0; i < vector.length; i++) {
            JsonNode value = values.get(i);
            if (!value.isNumber() || !Double.isFinite(value.asDouble())) {
                throw new ServiceUnavailableException("El servicio de embeddings devolvió una respuesta inesperada.", "AI_EMBEDDINGS_BAD_RESPONSE");
            }
            vector[i] = (float) value.asDouble();
        }
        return vector;
    }
}
