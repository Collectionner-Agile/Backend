package pe.collectioneer.recognition.application.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.recognition.application.dto.RecognitionResponse;
import pe.collectioneer.recognition.domain.model.CatalogCandidate;
import pe.collectioneer.recognition.domain.model.CatalogMatch;
import pe.collectioneer.recognition.domain.model.CommercialDecision;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.VisualIdentification;
import pe.collectioneer.recognition.domain.repository.VisionModelPort;
import pe.collectioneer.recognition.domain.service.CatalogMatcher;
import pe.collectioneer.recognition.domain.service.CommercialRules;
import pe.collectioneer.recognition.domain.service.ImageSignature;
import pe.collectioneer.shared.domain.ServiceUnavailableException;
import pe.collectioneer.shared.domain.UnsupportedContentException;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Photo → vision model → catalogue match → commercial rules. The conclusion is recorded so later
 * feedback can label it; the image is never logged and is persisted only when the user gave
 * training consent for this analysis.
 */
@Service
public class RecognizeProductUseCase {

    private static final Logger log = LoggerFactory.getLogger(RecognizeProductUseCase.class);

    private final VisionModelPort visionModel;
    private final CollectibleRepositoryPort collectibleRepository;
    private final AuctionRepositoryPort auctionRepository;
    private final RecognitionRateLimiter rateLimiter;
    private final RecognitionResultCache resultCache;
    private final RecognitionAnalysisRecorder recorder;
    private final long maxImageBytes;
    private final Clock clock;
    private final CatalogMatcher matcher = new CatalogMatcher();
    private final CommercialRules rules = new CommercialRules();

    public RecognizeProductUseCase(
            VisionModelPort visionModel,
            CollectibleRepositoryPort collectibleRepository,
            AuctionRepositoryPort auctionRepository,
            RecognitionRateLimiter rateLimiter,
            RecognitionResultCache resultCache,
            RecognitionAnalysisRecorder recorder,
            @Value("${recognition.max-image-bytes:5242880}") long maxImageBytes) {
        this.visionModel = visionModel;
        this.collectibleRepository = collectibleRepository;
        this.auctionRepository = auctionRepository;
        this.rateLimiter = rateLimiter;
        this.resultCache = resultCache;
        this.recorder = recorder;
        this.maxImageBytes = maxImageBytes;
        this.clock = Clock.systemUTC();
    }

    @Transactional(readOnly = true)
    public RecognitionResponse execute(Long userId, byte[] image, String idempotencyKey, Locale locale) {
        return execute(userId, image, idempotencyKey, locale, false);
    }

    @Transactional(readOnly = true)
    public RecognitionResponse execute(Long userId, byte[] image, String idempotencyKey, Locale locale, boolean trainingConsent) {
        if (idempotencyKey != null) {
            var cached = resultCache.get(userId, idempotencyKey);
            if (cached.isPresent()) return cached.get();
        }
        if (image == null || image.length == 0) {
            throw new UnsupportedContentException("Adjunta una fotografía para analizar.", "IMAGE_REQUIRED", false);
        }
        if (image.length > maxImageBytes) {
            throw new UnsupportedContentException("La imagen supera el tamaño máximo permitido.", "IMAGE_TOO_LARGE", true);
        }
        String mimeType = ImageSignature.detectMimeType(image).orElseThrow(() ->
                new UnsupportedContentException("Formato no admitido. Usa una fotografía JPEG, PNG o WebP.", "UNSUPPORTED_IMAGE_TYPE", false));
        if (!visionModel.isConfigured()) {
            throw new ServiceUnavailableException("El reconocimiento por imagen no está configurado en el servidor.", "AI_NOT_CONFIGURED");
        }

        rateLimiter.acquire(userId);
        List<CollectibleItem> collectibles = collectibleRepository.findAll();
        List<String> categories = collectibles.stream()
                .map(CollectibleItem::getCategory)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(category -> !category.isEmpty())
                .distinct()
                .sorted()
                .toList();

        VisualIdentification identification;
        try {
            identification = visionModel.identify(image, mimeType, categories);
        } catch (ServiceUnavailableException ex) {
            rateLimiter.release(userId);
            throw ex;
        }

        List<CatalogMatch> matches = matcher.match(identification, toCandidates(collectibles));
        CommercialDecision decision = rules.decide(identification, matches);
        log.info("Recognition completed: status={} reason={} matches={} model={}",
                decision.status(), decision.reasonCode(), matches.size(), identification.modelVersion());

        UUID analysisId = UUID.randomUUID();
        Instant analyzedAt = Instant.now(clock);
        String purchaseStatus = decision.status().name().toLowerCase(Locale.ROOT);
        RecognitionResponse response = new RecognitionResponse(
                analysisId.toString(),
                identification.detected(),
                identification.productName(),
                identification.category(),
                identification.catalogCategory(),
                identification.brand(),
                identification.model(),
                RecognitionResponse.attributeMap(identification.attributes()),
                identification.visibleText(),
                identification.confidence(),
                identification.ambiguities(),
                matches.isEmpty() ? null : RecognitionResponse.Match.from(matches.get(0)),
                matches.size() > 1 ? matches.subList(1, matches.size()).stream().map(RecognitionResponse.Match::from).toList() : List.of(),
                purchaseStatus,
                decision.reasonCode(),
                RecognitionReasons.describe(decision.reasonCode(), locale),
                decision.action().name().toLowerCase(Locale.ROOT),
                identification.modelVersion(),
                analyzedAt.toString());
        RecognitionAnalysisRecorder.recordQuietly(recorder, new RecognitionAnalysis(
                analysisId,
                userId,
                identification.detected(),
                identification.productName(),
                identification.category(),
                identification.catalogCategory(),
                identification.brand(),
                identification.model(),
                identification.confidence(),
                matches.isEmpty() ? null : matches.get(0).candidate().collectibleId(),
                purchaseStatus,
                identification.modelVersion(),
                trainingConsent,
                null,
                analyzedAt), image, mimeType);
        if (idempotencyKey != null) resultCache.put(userId, idempotencyKey, response);
        return response;
    }

    public boolean isEnabled() {
        return visionModel.isConfigured();
    }

    public String modelName() {
        return visionModel.modelName();
    }

    private List<CatalogCandidate> toCandidates(List<CollectibleItem> collectibles) {
        Instant now = Instant.now(clock);
        Map<Long, Auction> openAuctions = auctionRepository.findOpenAuctions().stream()
                .filter(auction -> auction.isOpen() && auction.getDeadline() != null && auction.getDeadline().isAfter(now))
                .collect(Collectors.toMap(Auction::getCollectibleId, Function.identity(), (first, second) -> first));
        return collectibles.stream()
                .map(item -> {
                    Auction auction = openAuctions.get(item.getId());
                    return new CatalogCandidate(
                            item.getId(),
                            item.getName(),
                            item.getDescription(),
                            item.getCategory(),
                            item.getPrimaryImageUrl(),
                            auction != null ? auction.getId() : null,
                            auction != null);
                })
                .toList();
    }
}
