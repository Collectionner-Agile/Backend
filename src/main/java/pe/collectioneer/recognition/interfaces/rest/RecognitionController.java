package pe.collectioneer.recognition.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import pe.collectioneer.recognition.application.dto.ConditionAssessmentResponse;
import pe.collectioneer.recognition.application.dto.RecognitionFeedbackRequest;
import pe.collectioneer.recognition.application.dto.RecognitionHistoryResponse;
import pe.collectioneer.recognition.application.dto.RecognitionResponse;
import pe.collectioneer.recognition.application.usecase.AssessConditionUseCase;
import pe.collectioneer.recognition.application.usecase.DeleteTrainingDataUseCase;
import pe.collectioneer.recognition.application.usecase.GetRecognitionHistoryUseCase;
import pe.collectioneer.recognition.application.usecase.RecognizeProductUseCase;
import pe.collectioneer.recognition.application.usecase.SubmitRecognitionFeedbackUseCase;
import pe.collectioneer.recognition.domain.model.TrainingDataDeletion;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.UnsupportedContentException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/recognition")
@Tag(name = "Recognition", description = "Reconocimiento de piezas por fotografía con IA y verificación contra el catálogo")
public class RecognitionController {

    private final RecognizeProductUseCase recognizeProductUseCase;
    private final SubmitRecognitionFeedbackUseCase submitFeedbackUseCase;
    private final GetRecognitionHistoryUseCase historyUseCase;
    private final DeleteTrainingDataUseCase deleteTrainingDataUseCase;
    private final AssessConditionUseCase assessConditionUseCase;

    public RecognitionController(
            RecognizeProductUseCase recognizeProductUseCase,
            SubmitRecognitionFeedbackUseCase submitFeedbackUseCase,
            GetRecognitionHistoryUseCase historyUseCase,
            DeleteTrainingDataUseCase deleteTrainingDataUseCase,
            AssessConditionUseCase assessConditionUseCase) {
        this.recognizeProductUseCase = recognizeProductUseCase;
        this.submitFeedbackUseCase = submitFeedbackUseCase;
        this.historyUseCase = historyUseCase;
        this.deleteTrainingDataUseCase = deleteTrainingDataUseCase;
        this.assessConditionUseCase = assessConditionUseCase;
    }

    @GetMapping("/status")
    @Operation(summary = "Indica si el reconocimiento por imagen está disponible")
    public ResponseEntity<Map<String, Object>> status() {
        return ResponseEntity.ok(Map.of(
                "enabled", recognizeProductUseCase.isEnabled(),
                "model", recognizeProductUseCase.modelName()));
    }

    @PostMapping(value = "/analyze", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Analizar una fotografía y verificarla contra el catálogo (Autenticado)")
    public ResponseEntity<RecognitionResponse> analyze(
            @RequestPart("image") MultipartFile image,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            // Opt-in from the app; without it the photo is discarded after answering.
            @RequestParam(value = "training_consent", defaultValue = "false") boolean trainingConsent,
            // Evaluation only (administrators): raw signals and an alternative prompt. Ignored for others.
            @RequestParam(value = "diagnostics", defaultValue = "false") boolean diagnostics,
            @RequestParam(value = "prompt_version", required = false) String promptVersion,
            Locale locale) {
        if (idempotencyKey != null && !idempotencyKey.matches("[A-Za-z0-9_-]{8,64}")) {
            throw new BusinessRuleValidationException("Idempotency-Key no válida.", "INVALID_IDEMPOTENCY_KEY");
        }
        byte[] bytes = bytesOf(image);
        boolean admin = SecurityUtils.isCurrentUserAdmin();
        RecognizeProductUseCase.EvaluationOptions options = admin
                ? new RecognizeProductUseCase.EvaluationOptions(promptVersion, diagnostics)
                : RecognizeProductUseCase.EvaluationOptions.NONE;
        RecognitionResponse response = recognizeProductUseCase.execute(
                SecurityUtils.getRequiredCurrentUserId(), bytes, idempotencyKey, locale, trainingConsent, options);
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(response);
    }

    @PostMapping(value = "/condition", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Valorizar el estado de una pieza con cinco fotos, antes de publicarla (Autenticado, opcional)")
    public ResponseEntity<ConditionAssessmentResponse> condition(
            // Not required here, so that no photo at all gets the same answer as the wrong number.
            @RequestPart(value = "images", required = false) List<MultipartFile> images,
            Locale locale) {
        List<byte[]> photos = images == null ? List.of() : images.stream().map(RecognitionController::bytesOf).toList();
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(assessConditionUseCase.execute(SecurityUtils.getRequiredCurrentUserId(), photos, locale));
    }

    private static byte[] bytesOf(MultipartFile image) {
        try {
            return image.getBytes();
        } catch (IOException ex) {
            throw new UnsupportedContentException("No se pudo leer la imagen enviada.", "IMAGE_UNREADABLE", false);
        }
    }

    @PostMapping("/{analysisId}/feedback")
    @Operation(summary = "Indicar si un análisis propio acertó, para entrenar el reconocimiento (Autenticado)")
    public ResponseEntity<Void> feedback(
            @PathVariable String analysisId,
            @Valid @RequestBody RecognitionFeedbackRequest request) {
        submitFeedbackUseCase.execute(SecurityUtils.getRequiredCurrentUserId(), analysisId, request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/history")
    @Operation(summary = "Historial de análisis propios, del más reciente al más antiguo (Autenticado)")
    public ResponseEntity<RecognitionHistoryResponse> history(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        RecognitionHistoryResponse response = historyUseCase.execute(SecurityUtils.getRequiredCurrentUserId(), page, size);
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(response);
    }

    @DeleteMapping("/training-data")
    @Operation(summary = "Retirar el consentimiento: borra las fotos y respuestas guardadas para entrenar (Autenticado)")
    public ResponseEntity<Map<String, Object>> deleteTrainingData() {
        TrainingDataDeletion deleted = deleteTrainingDataUseCase.execute(SecurityUtils.getRequiredCurrentUserId());
        return ResponseEntity.ok(Map.of(
                "deleted_photos", deleted.photos(),
                "deleted_feedback", deleted.feedback()));
    }
}
