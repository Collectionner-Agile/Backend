package pe.collectioneer.recognition.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pe.collectioneer.recognition.application.dto.RecognitionMetricsResponse;
import pe.collectioneer.recognition.application.dto.RecognitionResponse;
import pe.collectioneer.recognition.application.dto.ReviewQueueResponse;
import pe.collectioneer.recognition.application.dto.ReviewRequest;
import pe.collectioneer.recognition.application.usecase.CurateTrainingDataUseCase;
import pe.collectioneer.recognition.application.usecase.IndexCatalogMediaUseCase;
import pe.collectioneer.recognition.application.usecase.RecognitionMetricsUseCase;
import pe.collectioneer.recognition.application.usecase.RecognizeProductUseCase;
import pe.collectioneer.recognition.application.usecase.VisualCatalogSearch;
import pe.collectioneer.recognition.domain.model.EmbeddingCoverage;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.util.List;

/** Curation queue for consented training photos. Administrators only. */
@RestController
@RequestMapping("/api/v1/admin/recognition")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Recognition curation", description = "Revisión humana de las fotos de entrenamiento (solo administradores)")
public class RecognitionReviewController {

    private final CurateTrainingDataUseCase curation;
    private final RecognitionMetricsUseCase metrics;
    private final RecognizeProductUseCase recognition;
    private final IndexCatalogMediaUseCase indexer;

    public RecognitionReviewController(
            CurateTrainingDataUseCase curation,
            RecognitionMetricsUseCase metrics,
            RecognizeProductUseCase recognition,
            IndexCatalogMediaUseCase indexer) {
        this.curation = curation;
        this.metrics = metrics;
        this.recognition = recognition;
        this.indexer = indexer;
    }

    public record EvaluationConfig(
            @JsonProperty("model") String model,
            @JsonProperty("prompt_versions") List<String> promptVersions,
            RecognitionResponse.Thresholds thresholds,
            @JsonProperty("visual_search") VisualSearchConfig visualSearch
    ) {
    }

    /**
     * @param enabled    provider configured and pgvector table present
     * @param weights    blend used when visual search runs (text-only otherwise)
     * @param neighbours catalogue pieces each visual search returns
     */
    public record VisualSearchConfig(
            String provider,
            String model,
            boolean enabled,
            RecognitionResponse.Weights weights,
            int neighbours
    ) {
    }

    /** Indexing progress of catalogue photos for the configured embedding model. */
    public record EmbeddingStatus(
            String provider,
            String model,
            boolean enabled,
            Long photos,
            Long queued,
            Long done,
            Long pending,
            Long failed,
            Long skipped,
            Double coverage,
            @JsonProperty("recent_errors") List<String> recentErrors
    ) {
        static EmbeddingStatus of(IndexCatalogMediaUseCase indexer) {
            EmbeddingCoverage c = indexer.coverage().orElse(null);
            if (c == null) {
                return new EmbeddingStatus(indexer.provider(), indexer.modelName(), false,
                        null, null, null, null, null, null, null, List.of());
            }
            return new EmbeddingStatus(indexer.provider(), c.model(), true, c.photos(), c.queued(), c.done(),
                    c.pending(), c.failed(), c.skipped(), c.ratio(), c.recentErrors());
        }
    }

    public record RetryResult(int requeued) {
    }

    @GetMapping("/metrics")
    @Operation(summary = "Métricas semanales de calidad del reconocimiento (Admin)")
    public ResponseEntity<RecognitionMetricsResponse> metrics(@RequestParam(defaultValue = "8") int weeks) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(metrics.execute(weeks));
    }

    @GetMapping("/config")
    @Operation(summary = "Modelo, versiones de prompt y umbrales en uso, para la evaluación (Admin)")
    public ResponseEntity<EvaluationConfig> config() {
        VisualCatalogSearch visual = recognition.visualSearch();
        return ResponseEntity.ok(new EvaluationConfig(
                recognition.modelName(),
                recognition.promptVersions(),
                RecognitionResponse.Thresholds.from(recognition.thresholds()),
                new VisualSearchConfig(visual.provider(), visual.modelName(), visual.isEnabled(),
                        RecognitionResponse.Weights.from(recognition.weights()), visual.neighbours())));
    }

    @GetMapping("/embeddings")
    @Operation(summary = "Progreso del índice visual del catálogo: fotos con embedding, pendientes y errores (Admin)")
    public ResponseEntity<EmbeddingStatus> embeddings() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(EmbeddingStatus.of(indexer));
    }

    @PostMapping("/embeddings/retry-failed")
    @Operation(summary = "Vuelve a encolar las fotos cuyo embedding falló (Admin)")
    public ResponseEntity<RetryResult> retryFailedEmbeddings() {
        return ResponseEntity.ok(new RetryResult(indexer.retryFailed()));
    }

    @GetMapping("/review")
    @Operation(summary = "Cola de curación: pendientes (por prioridad) o revisadas (Admin)")
    public ResponseEntity<ReviewQueueResponse> queue(
            @RequestParam(defaultValue = "pending") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(curation.queue(status, page, size));
    }

    @GetMapping("/{analysisId}/photo")
    @Operation(summary = "Foto de entrenamiento de un análisis (Admin)")
    public ResponseEntity<byte[]> photo(@PathVariable String analysisId) {
        CurateTrainingDataUseCase.Photo photo = curation.photo(SecurityUtils.getRequiredCurrentUserId(), analysisId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore().cachePrivate())
                .contentType(MediaType.parseMediaType(photo.mimeType()))
                .header("X-Content-Type-Options", "nosniff")
                .body(photo.content());
    }

    @PutMapping("/{analysisId}/review")
    @Operation(summary = "Aceptar, corregir o descartar la etiqueta de una foto (Admin)")
    public ResponseEntity<ReviewQueueResponse.Review> review(
            @PathVariable String analysisId,
            @Valid @RequestBody ReviewRequest request) {
        return ResponseEntity.ok(curation.review(SecurityUtils.getRequiredCurrentUserId(), analysisId, request));
    }
}
