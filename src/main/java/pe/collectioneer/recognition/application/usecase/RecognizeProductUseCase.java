package pe.collectioneer.recognition.application.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import pe.collectioneer.auction.domain.model.Auction;
import pe.collectioneer.auction.domain.repository.AuctionRepositoryPort;
import pe.collectioneer.catalog.domain.model.Category;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CategoryRepositoryPort;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.catalog.domain.service.CategoryResolver;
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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Photo → vision model → catalogue match → commercial rules. The conclusion is recorded so later
 * feedback can label it; the image is never logged and is persisted only when the user gave
 * training consent for this analysis.
 *
 * <p>Not transactional on purpose: the vision call can take tens of seconds and must not hold a
 * database connection. Every read and write below runs in its own short transaction.
 */
@Service
public class RecognizeProductUseCase {

    private static final Logger log = LoggerFactory.getLogger(RecognizeProductUseCase.class);
    /** Shortlist size fetched from the database; the matcher ranks it and keeps the top 3. */
    static final int MAX_CANDIDATES = 200;

    private final VisionModelPort visionModel;
    private final CollectibleRepositoryPort collectibleRepository;
    private final CategoryRepositoryPort categoryRepository;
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
            CategoryRepositoryPort categoryRepository,
            AuctionRepositoryPort auctionRepository,
            RecognitionRateLimiter rateLimiter,
            RecognitionResultCache resultCache,
            RecognitionAnalysisRecorder recorder,
            @Value("${recognition.max-image-bytes:5242880}") long maxImageBytes) {
        this.visionModel = visionModel;
        this.collectibleRepository = collectibleRepository;
        this.categoryRepository = categoryRepository;
        this.auctionRepository = auctionRepository;
        this.rateLimiter = rateLimiter;
        this.resultCache = resultCache;
        this.recorder = recorder;
        this.maxImageBytes = maxImageBytes;
        this.clock = Clock.systemUTC();
    }

    public RecognitionResponse execute(Long userId, byte[] image, String idempotencyKey, Locale locale) {
        return execute(userId, image, idempotencyKey, locale, false);
    }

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

        RecognitionRateLimiter.Permit permit = rateLimiter.acquire(userId);
        CategoryResolver taxonomy = categoryRepository.resolver();
        // The model picks among the fixed taxonomy slugs, so its answer is a stable training label.
        List<String> categories = taxonomy.slugs().isEmpty() ? collectibleRepository.findDistinctCategories() : taxonomy.slugs();

        VisualIdentification raw;
        try {
            raw = visionModel.identify(image, mimeType, categories);
        } catch (ServiceUnavailableException ex) {
            rateLimiter.release(permit);
            throw ex;
        }
        Optional<Category> category = taxonomy.resolve(raw.catalogCategory()).or(() -> taxonomy.resolve(raw.category()));
        VisualIdentification identification = category.map(c -> raw.withCatalogCategory(c.slug())).orElse(raw);
        String categorySlug = category.map(Category::slug).orElse(null);
        String categoryName = category.map(c -> c.name(locale)).orElse(raw.catalogCategory());

        List<CollectibleItem> shortlist = shortlist(identification);
        List<CatalogMatch> matches = withOpenAuctions(matcher.match(identification, toCandidates(shortlist, taxonomy)), shortlist);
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
                categoryName,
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
                analyzedAt.toString(),
                categorySlug);
        RecognitionAnalysisRecorder.recordQuietly(recorder, new RecognitionAnalysis(
                analysisId,
                userId,
                identification.detected(),
                identification.productName(),
                identification.category(),
                categoryName,
                identification.brand(),
                identification.model(),
                identification.confidence(),
                matches.isEmpty() ? null : matches.get(0).candidate().collectibleId(),
                purchaseStatus,
                identification.modelVersion(),
                trainingConsent,
                null,
                analyzedAt,
                categorySlug), image, mimeType);
        if (idempotencyKey != null) resultCache.put(userId, idempotencyKey, response);
        return response;
    }

    public boolean isEnabled() {
        return visionModel.isConfigured();
    }

    public String modelName() {
        return visionModel.modelName();
    }

    /** Pieces sharing at least one informative word with what the model read. */
    private List<CollectibleItem> shortlist(VisualIdentification identification) {
        List<String> terms = searchTerms(CatalogMatcher.queryTokens(identification));
        return terms.isEmpty() ? List.of() : collectibleRepository.findSearchCandidates(terms, MAX_CANDIDATES);
    }

    /** Two-letter tokens ("de", "ps") match half the catalogue; keep them only if nothing else is left. */
    static List<String> searchTerms(Set<String> tokens) {
        List<String> informative = tokens.stream().filter(token -> token.length() >= 3).toList();
        return informative.isEmpty() ? List.copyOf(tokens) : informative;
    }

    private static List<CatalogCandidate> toCandidates(List<CollectibleItem> collectibles, CategoryResolver taxonomy) {
        return collectibles.stream()
                .map(item -> new CatalogCandidate(
                        item.getId(),
                        item.getName(),
                        item.getDescription(),
                        item.getCategory(),
                        item.getPrimaryImageUrl(),
                        null,
                        false,
                        taxonomy.resolve(item.getCategory()).map(Category::slug).orElse(null)))
                .toList();
    }

    /** Looks up auctions only for the few ranked matches, not for the whole catalogue. */
    private List<CatalogMatch> withOpenAuctions(List<CatalogMatch> matches, List<CollectibleItem> shortlist) {
        if (matches.isEmpty()) return matches;
        Map<Long, Long> activeAuctionByCollectible = new HashMap<>();
        for (CollectibleItem item : shortlist) {
            if (item.getActiveAuctionId() != null) activeAuctionByCollectible.put(item.getId(), item.getActiveAuctionId());
        }
        Instant now = Instant.now(clock);
        return matches.stream()
                .map(match -> {
                    CatalogCandidate candidate = match.candidate();
                    Long auctionId = activeAuctionByCollectible.get(candidate.collectibleId());
                    if (auctionId == null) return match;
                    return auctionRepository.findById(auctionId)
                            .filter(auction -> isOpenAt(auction, now))
                            .map(auction -> new CatalogMatch(candidate.withAuction(auction.getId(), true), match.score()))
                            .orElse(match);
                })
                .toList();
    }

    private static boolean isOpenAt(Auction auction, Instant now) {
        return auction.isOpen() && auction.getDeadline() != null && auction.getDeadline().isAfter(now);
    }
}
