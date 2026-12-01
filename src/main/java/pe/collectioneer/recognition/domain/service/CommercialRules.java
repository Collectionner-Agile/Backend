package pe.collectioneer.recognition.domain.service;

import pe.collectioneer.recognition.domain.model.CatalogCandidate;
import pe.collectioneer.recognition.domain.model.CatalogMatch;
import pe.collectioneer.recognition.domain.model.CommercialDecision;
import pe.collectioneer.recognition.domain.model.PurchaseStatus;
import pe.collectioneer.recognition.domain.model.RecognitionThresholds;
import pe.collectioneer.recognition.domain.model.SuggestedAction;
import pe.collectioneer.recognition.domain.model.VisualIdentification;

import java.util.List;

/**
 * What a scan can honestly say about the piece it recognised. A visual match never confirms a
 * purchase: only when it is unambiguous does it point to an open auction or a fixed-price sale,
 * and the piece's own page is where anything is bought. Every answer has its own reason code, so
 * the app can always offer a next step, including when the piece belongs to whoever scanned it.
 */
public final class CommercialRules {

    public static final double MIN_CONFIDENCE = RecognitionThresholds.DEFAULTS.minConfidence();
    public static final double STRONG_MATCH = RecognitionThresholds.DEFAULTS.strongMatch();
    public static final double MIN_MARGIN = RecognitionThresholds.DEFAULTS.minMargin();

    private final RecognitionThresholds thresholds;

    public CommercialRules() {
        this(RecognitionThresholds.DEFAULTS);
    }

    public CommercialRules(RecognitionThresholds thresholds) {
        this.thresholds = thresholds;
    }

    public CommercialDecision decide(VisualIdentification identification, List<CatalogMatch> matches) {
        if (!identification.imageUsable()) {
            return new CommercialDecision(PurchaseStatus.REQUIRES_VERIFICATION, SuggestedAction.RETAKE_PHOTO, "IMAGE_NOT_USABLE");
        }
        if (!identification.detected()) {
            return new CommercialDecision(PurchaseStatus.UNSUPPORTED_PRODUCT, SuggestedAction.RETAKE_PHOTO, "NO_PRODUCT_DETECTED");
        }
        if (!identification.collectible()) {
            return new CommercialDecision(PurchaseStatus.UNSUPPORTED_PRODUCT, SuggestedAction.RETAKE_PHOTO, "NOT_A_COLLECTIBLE");
        }
        Double confidence = identification.confidence();
        if (confidence != null && confidence < thresholds.minConfidence()) {
            return new CommercialDecision(PurchaseStatus.REQUIRES_VERIFICATION, SuggestedAction.RETAKE_PHOTO, "LOW_CONFIDENCE");
        }
        if (matches.isEmpty()) {
            return new CommercialDecision(PurchaseStatus.NOT_IN_CATALOG, SuggestedAction.REGISTER_ITEM, "NO_CATALOG_MATCH");
        }
        CatalogMatch best = matches.get(0);
        boolean ambiguous = matches.size() > 1 && best.score() - matches.get(1).score() < thresholds.minMargin();
        // A high score is not enough: pieces that only share a franchise or a maker also reach it.
        boolean weak = best.score() < thresholds.strongMatch()
                || !CatalogMatcher.namesAgree(identification, best.candidate());
        if (weak || ambiguous) {
            return new CommercialDecision(PurchaseStatus.REQUIRES_VERIFICATION, SuggestedAction.REVIEW_MATCHES,
                    ambiguous ? "AMBIGUOUS_MATCH" : "WEAK_MATCH");
        }
        return offerOf(best.candidate());
    }

    private static CommercialDecision offerOf(CatalogCandidate piece) {
        boolean own = piece.ownedByViewer();
        if (piece.openAuctionId() != null && piece.auctionOpen()) {
            return own
                    ? new CommercialDecision(PurchaseStatus.AVAILABLE, SuggestedAction.VIEW_RECORD, "OWN_OPEN_AUCTION")
                    : new CommercialDecision(PurchaseStatus.AVAILABLE, SuggestedAction.PLACE_BID, "OPEN_AUCTION");
        }
        if (piece.sale() != null) {
            // A reservation reads the same for both sides: the piece cannot be bought any more.
            if (piece.sale().reserved()) {
                return new CommercialDecision(PurchaseStatus.UNAVAILABLE, SuggestedAction.VIEW_RECORD, "SALE_RESERVED");
            }
            return new CommercialDecision(PurchaseStatus.AVAILABLE, SuggestedAction.VIEW_RECORD,
                    own ? "OWN_ON_SALE" : "ON_SALE");
        }
        return new CommercialDecision(PurchaseStatus.UNAVAILABLE, SuggestedAction.VIEW_RECORD,
                own ? "OWN_NOT_OFFERED" : "NOT_OFFERED");
    }
}
