package pe.collectioneer.recognition.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
import pe.collectioneer.recognition.application.usecase.RecognitionMetricsUseCase;
import pe.collectioneer.recognition.application.usecase.RecognizeProductUseCase;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

/** Curation queue for consented training photos. Administrators only. */
@RestController
@RequestMapping("/api/v1/admin/recognition")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Recognition curation", description = "Revisión humana de las fotos de entrenamiento (solo administradores)")
public class RecognitionReviewController {

    private final CurateTrainingDataUseCase curation;
    private final RecognitionMetricsUseCase metrics;
    private final RecognizeProductUseCase recognition;

    public RecognitionReviewController(
            CurateTrainingDataUseCase curation,
            RecognitionMetricsUseCase metrics,
            RecognizeProductUseCase recognition) {
        this.curation = curation;
        this.metrics = metrics;
        this.recognition = recognition;
    }

    public record EvaluationConfig(
            @com.fasterxml.jackson.annotation.JsonProperty("model") String model,
            @com.fasterxml.jackson.annotation.JsonProperty("prompt_versions") java.util.List<String> promptVersions,
            RecognitionResponse.Thresholds thresholds
    ) {
    }

    @GetMapping("/metrics")
    @Operation(summary = "Métricas semanales de calidad del reconocimiento (Admin)")
    public ResponseEntity<RecognitionMetricsResponse> metrics(@RequestParam(defaultValue = "8") int weeks) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(metrics.execute(weeks));
    }

    @GetMapping("/config")
    @Operation(summary = "Modelo, versiones de prompt y umbrales en uso, para la evaluación (Admin)")
    public ResponseEntity<EvaluationConfig> config() {
        return ResponseEntity.ok(new EvaluationConfig(
                recognition.modelName(),
                recognition.promptVersions(),
                RecognitionResponse.Thresholds.from(recognition.thresholds())));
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
