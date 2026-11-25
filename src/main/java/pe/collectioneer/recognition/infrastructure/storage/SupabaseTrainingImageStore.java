package pe.collectioneer.recognition.infrastructure.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import pe.collectioneer.recognition.domain.repository.TrainingImageStore;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Private Supabase Storage bucket for consented training photos, through the Storage REST API
 * with the project's service-role key (server-side only, never in the app). The bucket must be
 * private; nothing here creates signed or public URLs.
 */
@Component
@ConditionalOnProperty(name = "recognition.training-storage.provider", havingValue = "supabase")
public class SupabaseTrainingImageStore implements TrainingImageStore {

    private static final Logger log = LoggerFactory.getLogger(SupabaseTrainingImageStore.class);
    /** Kept well under the Storage API's per-request limit for bulk deletes. */
    private static final int DELETE_BATCH = 500;

    private final RestClient restClient;
    private final String serviceKey;
    private final String bucket;

    @Autowired
    public SupabaseTrainingImageStore(
            RestClient.Builder builder,
            @Value("${recognition.training-storage.supabase.url}") String url,
            @Value("${recognition.training-storage.supabase.service-key}") String serviceKey,
            @Value("${recognition.training-storage.supabase.bucket:recognition-training}") String bucket) {
        this(configure(builder, url), serviceKey, bucket);
    }

    SupabaseTrainingImageStore(RestClient restClient, String serviceKey, String bucket) {
        if (serviceKey == null || serviceKey.isBlank()) {
            throw new IllegalStateException("recognition.training-storage.supabase.service-key is required with provider=supabase");
        }
        this.restClient = restClient;
        this.serviceKey = serviceKey.trim();
        this.bucket = bucket;
    }

    static RestClient configure(RestClient.Builder builder, String url) {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(30));
        return builder.baseUrl(url.replaceAll("/+$", "")).requestFactory(factory).build();
    }

    @Override
    public boolean remote() {
        return true;
    }

    @Override
    public Optional<String> put(UUID analysisId, String mimeType, byte[] content) {
        // Flat key: the analysis id alone identifies the photo and carries no user data.
        String key = analysisId + extension(mimeType);
        try {
            restClient.post()
                    .uri("/storage/v1/object/{bucket}/{key}", bucket, key)
                    .headers(this::authorize)
                    .header("x-upsert", "true")
                    .contentType(MediaType.parseMediaType(mimeType))
                    .body(content)
                    .retrieve()
                    .toBodilessEntity();
            return Optional.of(key);
        } catch (RestClientException ex) {
            log.warn("Training photo upload failed: {}", describe(ex));
            throw new ServiceUnavailableException("No se pudo guardar la foto de entrenamiento.", "TRAINING_STORAGE_UNAVAILABLE");
        }
    }

    @Override
    public Optional<byte[]> load(String storageKey) {
        try {
            return Optional.ofNullable(restClient.get()
                    .uri("/storage/v1/object/{bucket}/{key}", bucket, storageKey)
                    .headers(this::authorize)
                    .retrieve()
                    .body(byte[].class));
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404 || ex.getStatusCode().value() == 400) return Optional.empty();
            log.warn("Training photo download failed: {}", describe(ex));
            throw new ServiceUnavailableException("No se pudo leer la foto de entrenamiento.", "TRAINING_STORAGE_UNAVAILABLE");
        } catch (RestClientException ex) {
            log.warn("Training photo download failed: {}", describe(ex));
            throw new ServiceUnavailableException("No se pudo leer la foto de entrenamiento.", "TRAINING_STORAGE_UNAVAILABLE");
        }
    }

    @Override
    public void deleteAll(Collection<String> storageKeys) {
        List<String> keys = new ArrayList<>(storageKeys);
        for (int from = 0; from < keys.size(); from += DELETE_BATCH) {
            List<String> batch = keys.subList(from, Math.min(keys.size(), from + DELETE_BATCH));
            try {
                restClient.method(HttpMethod.DELETE)
                        .uri("/storage/v1/object/{bucket}", bucket)
                        .headers(this::authorize)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("prefixes", batch))
                        .retrieve()
                        .toBodilessEntity();
            } catch (RestClientException ex) {
                log.warn("Training photo deletion failed: {}", describe(ex));
                throw new ServiceUnavailableException(
                        "No se pudieron borrar las fotos de entrenamiento. Inténtalo de nuevo.", "TRAINING_STORAGE_UNAVAILABLE");
            }
        }
    }

    private void authorize(org.springframework.http.HttpHeaders headers) {
        headers.setBearerAuth(serviceKey);
        headers.set("apikey", serviceKey);
    }

    static String extension(String mimeType) {
        return switch (mimeType) {
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };
    }

    private static String describe(RestClientException ex) {
        return ex instanceof RestClientResponseException response
                ? "HTTP " + response.getStatusCode().value()
                : ex.getClass().getSimpleName();
    }
}
