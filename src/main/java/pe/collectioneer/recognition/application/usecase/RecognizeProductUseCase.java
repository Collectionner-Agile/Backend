package pe.collectioneer.recognition.application.usecase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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
import pe.collectioneer.recognition.domain.model.MatchWeights;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionThresholds;
import pe.collectioneer.recognition.domain.model.VisualIdentification;
import pe.collectioneer.recognition.domain.repository.VisionModelPort;
import pe.collectioneer.recognition.domain.service.CatalogMatcher;
import pe.collectioneer.recognition.domain.service.CommercialRules;
import pe.collectioneer.recognition.domain.service.ImageSignature;
import pe.collectioneer.sales.domain.model.SaleStatus;
import pe.collectioneer.sales.domain.repository.SaleRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.ServiceUnavailableException;
import pe.collectioneer.shared.domain.UnsupportedContentException;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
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
    private final SaleRepositoryPort saleRepository;
    private final RecognitionRateLimiter rateLimiter;
    private final RecognitionResultCache resultCache;
    private final RecognitionAnalysisRecorder recorder;
    private final long maxImageBytes;
    private final Clock clock;
    private final RecognitionThresholds thresholds;
    private final CatalogMatcher matcher;
    private final CommercialRules rules;
    private final VisualCatalogSearch visualSearch;

    /** What an administrator may ask for when evaluating; ignored for everyone else (controller). */
    public record EvaluationOptions(String promptVersion, boolean diagnostics) {
        public static final EvaluationOptions NONE = new EvaluationOptions(null, false);
    }

    /**
     * How many unfiltered candidates diagnostics report: enough that re-weighting the signals
     * offline (ml/tune_hybrid.py) still finds every piece that could reach the top 3.
     */
    static final int DIAGNOSTIC_CANDIDATES = 25;

    @Autowired
    public RecognizeProductUseCase(
            VisionModelPort visionModel,
            CollectibleRepositoryPort collectibleRepository,
            CategoryRepositoryPort categoryRepository,
            AuctionRepositoryPort auctionRepository,
            SaleRepositoryPort saleRepository,
            RecognitionRateLimiter rateLimiter,
            RecognitionResultCache resultCache,
            RecognitionAnalysisRecorder recorder,
            @Value("${recognition.max-image-bytes:5242880}") long maxImageBytes,
            @Value("${recognition.thresholds.min-confidence:0.40}") double minConfidence,
            @Value("${recognition.thresholds.strong-match:0.60}") double strongMatch,
            @Value("${recognition.thresholds.min-margin:0.15}") double minMargin,
            @Value("${recognition.thresholds.min-match-score:0.30}") double minMatchScore,
            VisualCatalogSearch visualSearch,
            @Value("${recognition.hybrid.visual-weight:0.5}") double visualWeight,
            @Value("${recognition.hybrid.lexical-weight:0.4}") double lexicalWeight,
            @Value("${recognition.hybrid.category-weight:0.1}") double categoryWeight) {
        this(visionModel, collectibleRepository, categoryRepository, auctionRepository, saleRepository, rateLimiter,
                resultCache, recorder,
                maxImageBytes, new RecognitionThresholds(minConfidence, strongMatch, minMargin, minMatchScore),
                visualSearch, new MatchWeights(visualWeight, lexicalWeight, categoryWeight));
    }

    public RecognizeProductUseCase(
            VisionModelPort visionModel,
            CollectibleRepositoryPort collectibleRepository,
            CategoryRepositoryPort categoryRepository,
            AuctionRepositoryPort auctionRepository,
            SaleRepositoryPort saleRepository,
            RecognitionRateLimiter rateLimiter,
            RecognitionResultCache resultCache,
            RecognitionAnalysisRecorder recorder,
            long maxImageBytes) {
        this(visionModel, collectibleRepository, categoryRepository, auctionRepository, saleRepository, rateLimiter,
                resultCache, recorder,
                maxImageBytes, RecognitionThresholds.DEFAULTS);
    }

    RecognizeProductUseCase(
            VisionModelPort visionModel,
            CollectibleRepositoryPort collectibleRepository,
            CategoryRepositoryPort categoryRepository,
            AuctionRepositoryPort auctionRepository,
            SaleRepositoryPort saleRepository,
            RecognitionRateLimiter rateLimiter,
            RecognitionResultCache resultCache,
            RecognitionAnalysisRecorder recorder,
            long maxImageBytes,
            RecognitionThresholds thresholds) {
        this(visionModel, collectibleRepository, categoryRepository, auctionRepository, saleRepository, rateLimiter,
                resultCache, recorder,
                maxImageBytes, thresholds, VisualCatalogSearch.disabled(), MatchWeights.PROVISIONAL_HYBRID);
    }

    RecognizeProductUseCase(
            VisionModelPort visionModel,
            CollectibleRepositoryPort collectibleRepository,
            CategoryRepositoryPort categoryRepository,
            AuctionRepositoryPort auctionRepository,
            SaleRepositoryPort saleRepository,
            RecognitionRateLimiter rateLimiter,
            RecognitionResultCache resultCache,
            RecognitionAnalysisRecorder recorder,
            long maxImageBytes,
            RecognitionThresholds thresholds,
            VisualCatalogSearch visualSearch,
            MatchWeights weights) {
        this.thresholds = thresholds;
        this.matcher = new CatalogMatcher(thresholds.minMatchScore(), weights);
        this.rules = new CommercialRules(thresholds);
        this.visualSearch = visualSearch;
        this.visionModel = visionModel;
        this.collectibleRepository = collectibleRepository;
        this.categoryRepository = categoryRepository;
        this.auctionRepository = auctionRepository;
        this.saleRepository = saleRepository;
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
        return execute(userId, image, idempotencyKey, locale, trainingConsent, EvaluationOptions.NONE);
    }

    public RecognitionThresholds thresholds() {
        return thresholds;
    }

    public List<String> promptVersions() {
        return visionModel.promptVersions();
    }

    public MatchWeights weights() {
        return matcher.weights();
    }

    public VisualCatalogSearch visualSearch() {
        return visualSearch;
    }

    public RecognitionResponse execute(Long userId, byte[] image, String idempotencyKey, Locale locale, boolean trainingConsent,
                                       EvaluationOptions options) {
        if (options.promptVersion() != null && !visionModel.promptVersions().contains(options.promptVersion())) {
            throw new BusinessRuleValidationException(
                    "prompt_version debe ser uno de " + visionModel.promptVersions() + ".", "INVALID_PROMPT_VERSION");
        }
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

        // Started first so the embedding call overlaps the (slower) vision call. Not at all when the
        // configured blend gives the visual signal no weight: it would be a paid call for nothing.
        VisualCatalogSearch.Pending visualPending = matcher.weights().usesVisual()
                ? visualSearch.start(image, mimeType)
                : visualSearch.off();
        VisualIdentification raw;
        long started = System.nanoTime();
        try {
            raw = options.promptVersion() == null
                    ? visionModel.identify(image, mimeType, categories, locale)
                    : visionModel.identify(image, mimeType, categories, locale, options.promptVersion());
        } catch (ServiceUnavailableException ex) {
            visualPending.cancel();
            rateLimiter.release(permit);
            throw ex;
        } catch (RuntimeException ex) {
            visualPending.cancel();
            throw ex;
        }
        int latencyMs = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - started) / 1_000_000);
        String promptVersion = raw.promptVersion() != null ? raw.promptVersion()
                : options.promptVersion() != null ? options.promptVersion() : visionModel.promptVersion();
        Optional<Category> category = taxonomy.resolve(raw.catalogCategory()).or(() -> taxonomy.resolve(raw.category()));
        VisualIdentification identification = category.map(c -> raw.withCatalogCategory(c.slug())).orElse(raw);
        String categorySlug = category.map(Category::slug).orElse(null);
        String categoryName = category.map(c -> c.name(locale)).orElse(raw.catalogCategory());

        VisualCatalogSearch.Result visual = visualPending.await();
        Map<Long, Double> similarity = visual.used() ? visual.similarity() : Map.of();
        List<CollectibleItem> shortlist = shortlist(identification, similarity.keySet());
        List<CatalogCandidate> candidates = toCandidates(shortlist, taxonomy);
        List<CatalogMatch> matches = withOffers(matcher.match(identification, candidates, similarity), shortlist, userId);
        String visualModel = similarity.isEmpty() ? null : visual.model();
        CommercialDecision decision = rules.decide(identification, matches);
        log.info("Recognition completed: status={} reason={} matches={} model={} visual={}",
                decision.status(), decision.reasonCode(), matches.size(), identification.modelVersion(),
                visual.status().name().toLowerCase(Locale.ROOT));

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
                categorySlug,
                null);
        RecognitionResponse result = !options.diagnostics() ? response : response.withDiagnostics(new RecognitionResponse.Diagnostics(
                promptVersion,
                latencyMs,
                raw.inputTokens(),
                raw.outputTokens(),
                raw.imageUsable(),
                raw.detected(),
                raw.collectible(),
                shortlist.size(),
                RecognitionResponse.Thresholds.from(thresholds),
                matcher.rank(identification, candidates, similarity, DIAGNOSTIC_CANDIDATES).stream()
                        .map(match -> RecognitionResponse.Candidate.from(match, identification))
                        .toList(),
                new RecognitionResponse.VisualSearch(
                        visual.status().name().toLowerCase(Locale.ROOT),
                        visual.model(),
                        visual.latencyMs(),
                        similarity.size(),
                        visual.error()),
                RecognitionResponse.Weights.from(similarity.isEmpty() ? MatchWeights.LEXICAL_ONLY : matcher.weights())));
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
                categorySlug,
                new RecognitionAnalysis.Telemetry(promptVersion, latencyMs, raw.inputTokens(), raw.outputTokens(), visualModel)),
                image, mimeType);
        if (idempotencyKey != null) resultCache.put(userId, idempotencyKey, result);
        return result;
    }

    public boolean isEnabled() {
        return visionModel.isConfigured();
    }

    public String modelName() {
        return visionModel.modelName();
    }

    /**
     * Pieces sharing at least one informative word with what the model read, plus the pieces whose
     * photos look closest to this one (visual search), each once.
     */
    private List<CollectibleItem> shortlist(VisualIdentification identification, Set<Long> visualIds) {
        List<String> terms = searchTerms(CatalogMatcher.queryTokens(identification));
        List<CollectibleItem> lexical = terms.isEmpty() ? List.of() : collectibleRepository.findSearchCandidates(terms, MAX_CANDIDATES);
        if (visualIds.isEmpty()) return lexical;
        Set<Long> missing = new LinkedHashSet<>(visualIds);
        lexical.forEach(item -> missing.remove(item.getId()));
        if (missing.isEmpty()) return lexical;
        List<CollectibleItem> merged = new ArrayList<>(lexical);
        merged.addAll(collectibleRepository.findByIds(missing));
        return merged;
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

    /**
     * How each ranked match is offered right now, and whether it belongs to {@code viewerId}.
     * Auctions and sales are looked up only for these few, not for the whole catalogue.
     */
    private List<CatalogMatch> withOffers(List<CatalogMatch> matches, List<CollectibleItem> shortlist, Long viewerId) {
        if (matches.isEmpty()) return matches;
        Map<Long, CollectibleItem> pieces = new HashMap<>();
        shortlist.forEach(item -> pieces.put(item.getId(), item));
        Instant now = Instant.now(clock);
        return matches.stream()
                .map(match -> {
                    CollectibleItem item = pieces.get(match.candidate().collectibleId());
                    if (item == null) return match;
                    CatalogCandidate candidate = match.candidate()
                            .ownedByViewer(viewerId != null && viewerId.equals(item.getOwnerId()));
                    return match.withCandidate(withSale(withOpenAuction(candidate, item, now), item));
                })
                .toList();
    }

    private CatalogCandidate withOpenAuction(CatalogCandidate candidate, CollectibleItem item, Instant now) {
        if (item.getActiveAuctionId() == null) return candidate;
        return auctionRepository.findById(item.getActiveAuctionId())
                .filter(auction -> isOpenAt(auction, now))
                .map(auction -> candidate.withAuction(auction.getId(), true))
                .orElse(candidate);
    }

    private CatalogCandidate withSale(CatalogCandidate candidate, CollectibleItem item) {
        if (item.getActiveSaleId() == null) return candidate;
        return saleRepository.findById(item.getActiveSaleId())
                .filter(sale -> sale.getStatus().isOpen())
                .map(sale -> candidate.withSale(new CatalogCandidate.SaleOffer(
                        sale.getId(), sale.getStatus() == SaleStatus.RESERVED, sale.getPrice())))
                .orElse(candidate);
    }

    private static boolean isOpenAt(Auction auction, Instant now) {
        return auction.isOpen() && auction.getDeadline() != null && auction.getDeadline().isAfter(now);
    }
}
