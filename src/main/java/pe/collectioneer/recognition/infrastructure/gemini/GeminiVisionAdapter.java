package pe.collectioneer.recognition.infrastructure.gemini;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import pe.collectioneer.recognition.domain.model.ProductAttribute;
import pe.collectioneer.recognition.domain.model.VisualIdentification;
import pe.collectioneer.recognition.domain.repository.VisionModelPort;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CancellationException;

/**
 * Gemini generateContent adapter with structured JSON output. The API key is read from the
 * server environment only (GEMINI_API_KEY) and sent as a header, never in the URL or logs.
 */
@Component
public class GeminiVisionAdapter implements VisionModelPort {

    private static final Logger log = LoggerFactory.getLogger(GeminiVisionAdapter.class);
    /** A busy provider (429 or 5xx) answers fast, so it gets more tries than one that does not answer. */
    private static final int BUSY_ATTEMPTS = 3;
    private static final int NO_ANSWER_ATTEMPTS = 2;
    private static final long RETRY_DELAY_MS = 1000;
    private static final long DEFAULT_TIMEOUT_SECONDS = 25;
    /** The app gives up on a scan after 60 s: no try is started that could end later than this. */
    static final Duration RETRY_BUDGET = Duration.ofSeconds(52);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String model;
    private final long retryDelayMs;
    private final String promptVersion;
    private final Duration attemptTimeout;
    private final Duration retryBudget;

    /** Prompt versions this adapter knows. v1 is the original one; v2 is the phase 3 candidate. */
    public static final List<String> PROMPT_VERSIONS = List.of("v1", "v2");

    @Autowired
    public GeminiVisionAdapter(
            RestClient.Builder builder,
            ObjectMapper objectMapper,
            @Value("${gemini.api-key:}") String apiKey,
            @Value("${gemini.model:gemini-3.8-flash}") String model,
            @Value("${gemini.base-url:https://generativelanguage.googleapis.com}") String baseUrl,
            @Value("${gemini.timeout-seconds:25}") long timeoutSeconds,
            @Value("${recognition.prompt-version:v1}") String promptVersion) {
        this(configure(builder, baseUrl, timeoutSeconds), objectMapper, apiKey, model, RETRY_DELAY_MS, promptVersion,
                Duration.ofSeconds(timeoutSeconds), RETRY_BUDGET);
    }

    GeminiVisionAdapter(RestClient restClient, ObjectMapper objectMapper, String apiKey, String model, long retryDelayMs) {
        this(restClient, objectMapper, apiKey, model, retryDelayMs, "v1");
    }

    GeminiVisionAdapter(RestClient restClient, ObjectMapper objectMapper, String apiKey, String model, long retryDelayMs,
                        String promptVersion) {
        this(restClient, objectMapper, apiKey, model, retryDelayMs, promptVersion,
                Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS), RETRY_BUDGET);
    }

    GeminiVisionAdapter(RestClient restClient, ObjectMapper objectMapper, String apiKey, String model, long retryDelayMs,
                        String promptVersion, Duration attemptTimeout, Duration retryBudget) {
        if (!PROMPT_VERSIONS.contains(promptVersion)) {
            throw new IllegalStateException("recognition.prompt-version must be one of " + PROMPT_VERSIONS);
        }
        this.restClient = restClient;
        this.objectMapper = objectMapper;
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        this.retryDelayMs = retryDelayMs;
        this.promptVersion = promptVersion;
        this.attemptTimeout = attemptTimeout;
        this.retryBudget = retryBudget;
    }

    static RestClient configure(RestClient.Builder builder, String baseUrl, long timeoutSeconds) {
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));
        return builder.baseUrl(baseUrl).requestFactory(factory).build();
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
    public String promptVersion() {
        return promptVersion;
    }

    @Override
    public List<String> promptVersions() {
        return PROMPT_VERSIONS;
    }

    @Override
    public VisualIdentification identify(byte[] image, String mimeType, List<String> catalogCategories, Locale language) {
        return identify(image, mimeType, catalogCategories, language, promptVersion);
    }

    @Override
    public VisualIdentification identify(byte[] image, String mimeType, List<String> catalogCategories, Locale language,
                                         String version) {
        if (!isConfigured()) {
            throw new ServiceUnavailableException("El reconocimiento por imagen no está configurado en el servidor.", "AI_NOT_CONFIGURED");
        }
        if (!PROMPT_VERSIONS.contains(version)) {
            throw new IllegalArgumentException("unknown prompt version " + version);
        }
        Map<String, Object> body = requestBody(image, mimeType, catalogCategories, version, language);
        JsonNode response = callWithRetry(body);
        return withUsage(parse(response), response, version);
    }

    /** Adds the prompt version and the token counts Gemini reports (usageMetadata). */
    static VisualIdentification withUsage(VisualIdentification parsed, JsonNode response, String version) {
        JsonNode usage = response == null ? null : response.path("usageMetadata");
        Integer input = usage != null && usage.path("promptTokenCount").isNumber() ? usage.get("promptTokenCount").asInt() : null;
        Integer output = usage != null && usage.path("candidatesTokenCount").isNumber() ? usage.get("candidatesTokenCount").asInt() : null;
        if (usage != null && usage.path("thoughtsTokenCount").isNumber()) {
            output = (output == null ? 0 : output) + usage.get("thoughtsTokenCount").asInt();
        }
        return new VisualIdentification(parsed.detected(), parsed.collectible(), parsed.productName(), parsed.category(),
                parsed.catalogCategory(), parsed.brand(), parsed.model(), parsed.visibleText(), parsed.attributes(),
                parsed.confidence(), parsed.ambiguities(), parsed.searchKeywords(), parsed.imageUsable(),
                parsed.modelVersion(), version, input, output);
    }

    /** One generateContent call, retried as above. Also used by {@link GeminiConditionAdapter}. */
    JsonNode callWithRetry(Map<String, Object> body) {
        long start = System.nanoTime();
        for (int attempt = 1; ; attempt++) {
            try {
                return restClient.post()
                        .uri("/v1beta/models/{model}:generateContent", model)
                        .header("x-goog-api-key", apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(JsonNode.class);
            } catch (RestClientResponseException ex) {
                int status = ex.getStatusCode().value();
                boolean retryable = status == 429 || status >= 500;
                log.warn("Gemini request failed with HTTP {} (attempt {})", status, attempt);
                if (retryable && retryAfterPause(attempt, BUSY_ATTEMPTS, start)) continue;
                if (status == 401 || status == 403) {
                    throw new ServiceUnavailableException("El proveedor de IA rechazó las credenciales del servidor.", "AI_PROVIDER_AUTH");
                }
                if (retryable) {
                    throw new ServiceUnavailableException("El servicio de IA está ocupado. Inténtalo en unos minutos.", "AI_PROVIDER_BUSY");
                }
                throw new ServiceUnavailableException("El servicio de IA no pudo procesar la imagen.", "AI_REQUEST_REJECTED");
            } catch (ResourceAccessException | CancellationException ex) {
                // CancellationException: Spring's read timer cancelled the wait, which it does not translate.
                noAnswer(attempt, start);
            } catch (RestClientException ex) {
                // The same timer firing while the answer is being read.
                if (!isCutShort(ex)) {
                    log.warn("Gemini answered with a body that could not be read");
                    throw new ServiceUnavailableException("La respuesta del servicio de IA no tuvo el formato esperado.", "AI_INVALID_RESPONSE");
                }
                noAnswer(attempt, start);
            }
        }
    }

    /** Returns when another try is to be made; otherwise the scan ends as timed out. */
    private void noAnswer(int attempt, long start) {
        log.warn("Gemini request timed out or could not connect (attempt {})", attempt);
        if (!retryAfterPause(attempt, NO_ANSWER_ATTEMPTS, start)) {
            throw new ServiceUnavailableException("El servicio de IA tardó demasiado en responder.", "AI_TIMEOUT");
        }
    }

    /** Waits, twice as long each time, if there are tries left and time for one more to finish. */
    private boolean retryAfterPause(int attempt, int maxAttempts, long start) {
        long delayMs = retryDelayMs << (attempt - 1);
        Duration worstEnd = Duration.ofNanos(System.nanoTime() - start).plusMillis(delayMs).plus(attemptTimeout);
        if (attempt >= maxAttempts || worstEnd.compareTo(retryBudget) > 0) return false;
        pause(delayMs);
        return true;
    }

    /** True when reading the body failed because the connection did, not because of what it said. */
    private static boolean isCutShort(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof JsonProcessingException) return false;
            if (cause instanceof IOException) return true;
        }
        return false;
    }

    private void pause(long delayMs) {
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("El análisis fue interrumpido.", "AI_INTERRUPTED");
        }
    }

    Map<String, Object> requestBody(byte[] image, String mimeType, List<String> catalogCategories, String version,
                                    Locale language) {
        Map<String, Object> inlineData = Map.of("mimeType", mimeType, "data", Base64.getEncoder().encodeToString(image));
        List<Map<String, Object>> parts = List.of(
                Map.of("inlineData", inlineData),
                Map.of("text", ("v2".equals(version) ? promptV2(catalogCategories) : prompt(catalogCategories))
                        + languageRule(language)));
        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseSchema", schema(catalogCategories));
        generationConfig.put("temperature", 0.1);
        return Map.of(
                "contents", List.of(Map.of("role", "user", "parts", parts)),
                "generationConfig", generationConfig);
    }

    static String prompt(List<String> catalogCategories) {
        return """
                You identify collectible objects (retro video games, consoles, trading cards, LEGO sets, \
                figures, watches, records, memorabilia) in a single photograph for a collectors' catalogue.
                Rules:
                - Report only what is visible. Never invent specifications, prices, editions, years, \
                serial numbers or stock that cannot be read or seen in the image.
                - Use null for brand or model when they are not legible or recognisable with certainty.
                - visible_text: transcribe legible text exactly as printed (max 10 short items).
                - attributes: observable traits only (colour, material, packaging present, condition \
                signs, platform, set number if printed).
                - confidence: 0..1 probability that product_name is the correct identification.
                - ambiguities: what is uncertain or missing (e.g. "label not legible", "could be a reproduction").
                - search_keywords: up to 8 short terms useful to search a catalogue by name.
                - image_usable=false when the photo is too blurry, dark or cropped to judge.
                - detected=false when no product is shown; is_collectible=false for ordinary goods.
                - catalog_category: the id of the closest catalogue category from the list below, copied exactly, or null if none fits.
                Catalogue categories: %s
                """.formatted(catalogCategories.isEmpty() ? "(none registered)" : String.join(" | ", catalogCategories));
    }

    /**
     * Phase 3 candidate. Same JSON schema as v1, so nothing downstream changes; it asks for the
     * evidence that separates near-identical pieces (set or catalogue numbers, edition, region,
     * language of the printed text), states how to grade confidence, and asks to flag signs of a
     * reproduction. Becomes the default only if it beats v1 on the golden set.
     */
    static String promptV2(List<String> catalogCategories) {
        return """
                You identify collectible objects (retro video games, consoles, trading cards, LEGO sets, \
                figures, watches, records, memorabilia) in a single photograph for a collectors' catalogue.
                Rules:
                - Report only what is visible. Never invent specifications, prices, editions, years, \
                serial numbers or stock that cannot be read or seen in the image.
                - product_name: the most specific name the evidence supports, e.g. \
                "Super Mario 64 (Nintendo 64, Japan)" rather than "video game".
                - brand / model: null when not legible or recognisable with certainty. model is the \
                manufacturer reference or set number when printed (e.g. "75252", "6139-6002", "NUS-006").
                - visible_text: transcribe legible text exactly as printed (max 10 short items).
                - attributes: observable traits only. When visible, include these names: \
                "set_number", "edition" (first edition, limited, ...), "region" (PAL, NTSC-J, ...), \
                "platform", "grading" (e.g. "PSA 8"), "packaging" (sealed, boxed, loose), \
                "text_language" (ISO 639-1 code of the printed text), plus colour, material and condition signs.
                - confidence: 0..1 that product_name is right. Use >= 0.9 only when the name AND the \
                model, set number or edition are legible or unmistakable; 0.5-0.8 when the product is \
                clear but the exact edition is not; below 0.4 when you are guessing.
                - ambiguities: what is uncertain or missing. Prefix signs of a fake or reprint with \
                "possible reproduction:" (wrong fonts or colours, missing hologram or serial, unusual printing).
                - search_keywords: up to 8 terms useful to find the piece in a catalogue: exact title, \
                set or model numbers, and the title in English and Spanish when they differ.
                - image_usable=false when the photo is too blurry, dark or cropped to judge.
                - detected=false when no product is shown; is_collectible=false for ordinary goods.
                - catalog_category: the id of the closest catalogue category from the list below, copied exactly, or null if none fits.
                Catalogue categories: %s
                """.formatted(catalogCategories.isEmpty() ? "(none registered)" : String.join(" | ", catalogCategories));
    }

    /**
     * Only the free text a person reads follows the app's language. Attribute names are keys the app
     * translates itself, and the other fields are what the catalogue search compares with records.
     * Spanish unless the app is in English, the same choice the reason texts make.
     */
    static String languageRule(Locale language) {
        String name = language != null && "en".equals(language.getLanguage()) ? "English" : "Spanish";
        return """
                Language rules:
                - Write every attributes[].value and every ambiguities item in %s.
                - Do not translate attributes[].name (keep it in English, snake_case). A prefix the rules \
                above ask for stays exactly as written.
                - product_name, brand, model, visible_text and search_keywords are not affected by these \
                language rules: fill them as the rules above say.
                - Inside values, keep proper names, edition titles, platform names, codes, grades and \
                numbers as they are; text_language stays an ISO code.
                """.formatted(name);
    }

    static Map<String, Object> schema(List<String> catalogCategories) {
        Map<String, Object> nullableString = Map.of("type", "STRING", "nullable", true);
        Map<String, Object> stringArray = Map.of("type", "ARRAY", "items", Map.of("type", "STRING"));
        Map<String, Object> catalogCategory = new LinkedHashMap<>(nullableString);
        if (!catalogCategories.isEmpty()) catalogCategory.put("enum", catalogCategories);

        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("image_usable", Map.of("type", "BOOLEAN"));
        properties.put("detected", Map.of("type", "BOOLEAN"));
        properties.put("is_collectible", Map.of("type", "BOOLEAN"));
        properties.put("product_name", nullableString);
        properties.put("category", nullableString);
        properties.put("catalog_category", catalogCategory);
        properties.put("brand", nullableString);
        properties.put("model", nullableString);
        properties.put("visible_text", stringArray);
        properties.put("attributes", Map.of("type", "ARRAY", "items", Map.of(
                "type", "OBJECT",
                "properties", Map.of("name", Map.of("type", "STRING"), "value", Map.of("type", "STRING")),
                "required", List.of("name", "value"))));
        properties.put("confidence", Map.of("type", "NUMBER"));
        properties.put("ambiguities", stringArray);
        properties.put("search_keywords", stringArray);
        return Map.of(
                "type", "OBJECT",
                "properties", properties,
                "required", List.of("image_usable", "detected", "is_collectible", "confidence",
                        "visible_text", "attributes", "ambiguities", "search_keywords"));
    }

    VisualIdentification parse(JsonNode response) {
        JsonNode candidate = response == null ? null : response.path("candidates").path(0);
        String modelVersion = response != null && response.hasNonNull("modelVersion") ? response.get("modelVersion").asText() : model;
        if (candidate == null || candidate.isMissingNode()) {
            String blockReason = response == null ? "" : response.path("promptFeedback").path("blockReason").asText("");
            log.warn("Gemini returned no candidates (blockReason={})", blockReason);
            return unusable(modelVersion);
        }
        if ("SAFETY".equals(candidate.path("finishReason").asText())) {
            log.warn("Gemini withheld the answer for safety reasons");
            return unusable(modelVersion);
        }
        StringBuilder text = new StringBuilder();
        for (JsonNode part : candidate.path("content").path("parts")) {
            if (part.path("thought").asBoolean(false)) continue;
            if (part.hasNonNull("text")) text.append(part.get("text").asText());
        }
        JsonNode json;
        try {
            json = objectMapper.readTree(text.toString());
        } catch (Exception ex) {
            log.warn("Gemini returned a non-JSON answer");
            throw new ServiceUnavailableException("La respuesta del servicio de IA no tuvo el formato esperado.", "AI_INVALID_RESPONSE");
        }
        if (json == null || !json.isObject()) {
            throw new ServiceUnavailableException("La respuesta del servicio de IA no tuvo el formato esperado.", "AI_INVALID_RESPONSE");
        }
        List<ProductAttribute> attributes = new ArrayList<>();
        for (JsonNode attribute : json.path("attributes")) {
            attributes.add(new ProductAttribute(text(attribute, "name"), text(attribute, "value")));
        }
        Double confidence = json.path("confidence").isNumber() ? json.get("confidence").asDouble() : null;
        return new VisualIdentification(
                json.path("detected").asBoolean(false),
                json.path("is_collectible").asBoolean(false),
                text(json, "product_name"),
                text(json, "category"),
                text(json, "catalog_category"),
                text(json, "brand"),
                text(json, "model"),
                strings(json.path("visible_text"), 10),
                attributes.size() > 12 ? attributes.subList(0, 12) : attributes,
                confidence,
                strings(json.path("ambiguities"), 6),
                strings(json.path("search_keywords"), 8),
                json.path("image_usable").asBoolean(true),
                modelVersion);
    }

    private static VisualIdentification unusable(String modelVersion) {
        return new VisualIdentification(false, false, null, null, null, null, null,
                List.of(), List.of(), null, List.of(), List.of(), false, modelVersion);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isTextual()) return null;
        String trimmed = value.asText().trim();
        return trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed) ? null : truncate(trimmed, 160);
    }

    private static List<String> strings(JsonNode array, int max) {
        List<String> values = new ArrayList<>();
        for (JsonNode item : array) {
            if (values.size() >= max) break;
            if (item.isTextual() && !item.asText().isBlank()) values.add(truncate(item.asText().trim(), 160));
        }
        return values;
    }

    private static String truncate(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }
}
