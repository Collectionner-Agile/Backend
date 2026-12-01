package pe.collectioneer.recognition.application.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import pe.collectioneer.recognition.application.dto.ConditionAssessmentResponse;
import pe.collectioneer.recognition.domain.model.ConditionAssessment;
import pe.collectioneer.recognition.domain.model.ConditionOpinion;
import pe.collectioneer.recognition.domain.model.ConditionPhoto;
import pe.collectioneer.recognition.domain.repository.ConditionAssessmentRepositoryPort;
import pe.collectioneer.recognition.domain.repository.ConditionModelPort;
import pe.collectioneer.recognition.domain.service.ImageSignature;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.ConditionGrade;
import pe.collectioneer.shared.domain.ServiceUnavailableException;
import pe.collectioneer.shared.domain.UnsupportedContentException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * HU11: five photos → vision model → one score of the closed scale, recorded so a publication can
 * copy it. Any failure ends in CONDITION_UNAVAILABLE and publishing without a score stays open.
 * The photos are neither stored nor logged. Shares the scan's rate limit: both are paid calls.
 *
 * <p>Not transactional on purpose, like a scan: the model call can take tens of seconds.
 */
@Service
public class AssessConditionUseCase {

    private static final Logger log = LoggerFactory.getLogger(AssessConditionUseCase.class);
    static final int PHOTOS = 5;

    private final ConditionModelPort model;
    private final ConditionAssessmentRepositoryPort assessments;
    private final RecognitionRateLimiter rateLimiter;
    private final long maxImageBytes;

    public AssessConditionUseCase(ConditionModelPort model, ConditionAssessmentRepositoryPort assessments,
                                  RecognitionRateLimiter rateLimiter,
                                  @Value("${recognition.max-image-bytes:5242880}") long maxImageBytes) {
        this.model = model;
        this.assessments = assessments;
        this.rateLimiter = rateLimiter;
        this.maxImageBytes = maxImageBytes;
    }

    public ConditionAssessmentResponse execute(Long userId, List<byte[]> images, Locale locale) {
        List<ConditionPhoto> photos = validated(images);
        if (!model.isConfigured()) throw unavailable();

        RecognitionRateLimiter.Permit permit = rateLimiter.acquire(userId);
        ConditionOpinion opinion;
        try {
            opinion = model.assess(photos, locale);
        } catch (ServiceUnavailableException ex) {
            // No answer came: the use does not count.
            rateLimiter.release(permit);
            log.warn("Condition assessment failed: {}", ex.getErrorCode());
            throw unavailable();
        } catch (RuntimeException ex) {
            log.warn("Condition assessment failed: {}", ex.getClass().getSimpleName());
            throw unavailable();
        }
        // From here the model has answered, so the use counts even if the answer is no good.
        ConditionGrade grade = ConditionGrade.parse(opinion.score()).orElseThrow(() -> {
            log.warn("Condition assessment gave no score of the scale");
            return unavailable();
        });
        ConditionAssessment assessment = new ConditionAssessment(UUID.randomUUID(), userId, grade,
                opinion.observations(), opinion.modelVersion(),
                // The database keeps microseconds: what is answered now is what is read back later.
                Instant.now().truncatedTo(ChronoUnit.MICROS), null, opinion.price());
        assessments.save(assessment);
        return ConditionAssessmentResponse.from(assessment);
    }

    /** Exactly five photos, with the type and size limits of a scan. */
    private List<ConditionPhoto> validated(List<byte[]> images) {
        if (images == null || images.size() != PHOTOS || images.stream().anyMatch(image -> image.length == 0)) {
            throw new BusinessRuleValidationException(
                    "La valorización por IA necesita exactamente cinco fotos.", "CONDITION_FIVE_PHOTOS_REQUIRED");
        }
        return images.stream().map(image -> {
            if (image.length > maxImageBytes) {
                throw new UnsupportedContentException(
                        "La imagen supera el tamaño máximo permitido.", "IMAGE_TOO_LARGE", true);
            }
            String mimeType = ImageSignature.detectMimeType(image).orElseThrow(() -> new UnsupportedContentException(
                    "Formato no admitido. Usa una fotografía JPEG, PNG o WebP.", "UNSUPPORTED_IMAGE_TYPE", false));
            return new ConditionPhoto(image, mimeType);
        }).toList();
    }

    private static ServiceUnavailableException unavailable() {
        return new ServiceUnavailableException(
                "No pudimos valorizar el estado con IA. Puedes intentarlo de nuevo o publicar la pieza sin valorización.",
                "CONDITION_UNAVAILABLE");
    }
}
