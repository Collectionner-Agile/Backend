package pe.collectioneer.recognition.domain.service;

import pe.collectioneer.recognition.domain.model.CatalogMatch;
import pe.collectioneer.recognition.domain.model.CommercialDecision;
import pe.collectioneer.recognition.domain.model.PurchaseStatus;
import pe.collectioneer.recognition.domain.model.RecognitionThresholds;
import pe.collectioneer.recognition.domain.model.SuggestedAction;
import pe.collectioneer.recognition.domain.model.VisualIdentification;

import java.util.List;

/**
 * Collectioneer offers objects only through auctions; there is no fixed-price checkout in the
 * backend. A visual match therefore never confirms a purchase: at most it points to an open auction
 * where the final price is set by bidding, and only when the match is unambiguous.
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
        if (best.score() < thresholds.strongMatch() || ambiguous) {
            return new CommercialDecision(PurchaseStatus.REQUIRES_VERIFICATION, SuggestedAction.REVIEW_MATCHES,
                    ambiguous ? "AMBIGUOUS_MATCH" : "WEAK_MATCH");
        }
        if (best.candidate().openAuctionId() != null && best.candidate().auctionOpen()) {
            return new CommercialDecision(PurchaseStatus.AVAILABLE, SuggestedAction.PLACE_BID, "OPEN_AUCTION");
        }
        return new CommercialDecision(PurchaseStatus.UNAVAILABLE, SuggestedAction.VIEW_RECORD, "NOT_OFFERED");
    }
}
