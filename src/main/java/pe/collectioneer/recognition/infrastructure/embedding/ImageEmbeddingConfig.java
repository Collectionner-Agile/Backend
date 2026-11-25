package pe.collectioneer.recognition.infrastructure.embedding;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import pe.collectioneer.recognition.domain.repository.ImageEmbeddingPort;
import pe.collectioneer.recognition.infrastructure.gemini.GeminiImageEmbeddingAdapter;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Locale;

/**
 * Picks the image embedding provider (plan phase 4, ADR 0005). {@code none} (default) keeps
 * recognition text-only, exactly as before; {@code gemini} uses the Gemini API key already set
 * for the vision model; {@code http} calls a self-hosted service.
 */
@Configuration
public class ImageEmbeddingConfig {

    @Bean
    public ImageEmbeddingPort imageEmbeddingPort(
            RestClient.Builder builder,
            @Value("${recognition.embeddings.provider:none}") String provider,
            @Value("${recognition.embeddings.model:gemini-embedding-2}") String model,
            @Value("${recognition.embeddings.timeout-seconds:10}") long timeoutSeconds,
            @Value("${gemini.api-key:}") String geminiApiKey,
            @Value("${gemini.base-url:https://generativelanguage.googleapis.com}") String geminiBaseUrl,
            @Value("${recognition.embeddings.http.url:}") String httpUrl,
            @Value("${recognition.embeddings.http.token:}") String httpToken) {
        return switch (provider.trim().toLowerCase(Locale.ROOT)) {
            case "", "none" -> ImageEmbeddingPort.DISABLED;
            case "gemini" -> new GeminiImageEmbeddingAdapter(client(builder, geminiBaseUrl, timeoutSeconds), geminiApiKey, model);
            case "http" -> {
                if (httpUrl.isBlank()) {
                    throw new IllegalStateException("recognition.embeddings.provider=http needs RECOGNITION_EMBEDDINGS_URL");
                }
                yield new HttpImageEmbeddingAdapter(client(builder, httpUrl, timeoutSeconds), httpUrl, httpToken, model);
            }
            default -> throw new IllegalStateException("recognition.embeddings.provider must be none, gemini or http");
        };
    }

    private static RestClient client(RestClient.Builder builder, String baseUrl, long timeoutSeconds) {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
        return builder.clone().baseUrl(baseUrl).requestFactory(factory).build();
    }
}
