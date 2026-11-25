package pe.collectioneer.recognition.interfaces.rest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import pe.collectioneer.recognition.application.dto.RecognitionFeedbackRequest;
import pe.collectioneer.recognition.application.dto.RecognitionResponse;
import pe.collectioneer.recognition.application.usecase.RecognizeProductUseCase;
import pe.collectioneer.recognition.application.usecase.SubmitRecognitionFeedbackUseCase;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.UnsupportedContentException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/recognition")
@Tag(name = "Recognition", description = "Reconocimiento de piezas por fotografía con IA y verificación contra el catálogo")
public class RecognitionController {

    private final RecognizeProductUseCase recognizeProductUseCase;
    private final SubmitRecognitionFeedbackUseCase submitFeedbackUseCase;

    public RecognitionController(
            RecognizeProductUseCase recognizeProductUseCase,
            SubmitRecognitionFeedbackUseCase submitFeedbackUseCase) {
        this.recognizeProductUseCase = recognizeProductUseCase;
        this.submitFeedbackUseCase = submitFeedbackUseCase;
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
            Locale locale) {
        if (idempotencyKey != null && !idempotencyKey.matches("[A-Za-z0-9_-]{8,64}")) {
            throw new BusinessRuleValidationException("Idempotency-Key no válida.", "INVALID_IDEMPOTENCY_KEY");
        }
        byte[] bytes;
        try {
            bytes = image.getBytes();
        } catch (IOException ex) {
            throw new UnsupportedContentException("No se pudo leer la imagen enviada.", "IMAGE_UNREADABLE", false);
        }
        RecognitionResponse response = recognizeProductUseCase.execute(
                SecurityUtils.getRequiredCurrentUserId(), bytes, idempotencyKey, locale, trainingConsent);
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(response);
    }

    @PostMapping("/{analysisId}/feedback")
    @Operation(summary = "Indicar si un análisis propio acertó, para entrenar el reconocimiento (Autenticado)")
    public ResponseEntity<Void> feedback(
            @PathVariable String analysisId,
            @Valid @RequestBody RecognitionFeedbackRequest request) {
        submitFeedbackUseCase.execute(SecurityUtils.getRequiredCurrentUserId(), analysisId, request);
        return ResponseEntity.noContent().build();
    }
}
