package pe.collectioneer.recognition.domain.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.recognition.domain.model.CatalogCandidate;
import pe.collectioneer.recognition.domain.model.CatalogMatch;
import pe.collectioneer.recognition.domain.model.CommercialDecision;
import pe.collectioneer.recognition.domain.model.PurchaseStatus;
import pe.collectioneer.recognition.domain.model.SuggestedAction;
import pe.collectioneer.recognition.domain.model.VisualIdentification;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RecognitionDomainTest {

    private final CatalogMatcher matcher = new CatalogMatcher();
    private final CommercialRules rules = new CommercialRules();

    private static final CatalogCandidate ZELDA = new CatalogCandidate(1L, "The Legend of Zelda: Ocarina of Time",
            "Cartucho N64 con caja y manual", "Videojuegos Retro", null, 10L, true);
    private static final CatalogCandidate MARIO = new CatalogCandidate(2L, "Super Mario 64",
            "Cartucho N64 original", "Videojuegos Retro", null, null, false);
    private static final CatalogCandidate WATCH = new CatalogCandidate(3L, "Omega Speedmaster 1969",
            "Reloj cronógrafo manual", "Relojería Vintage", null, null, false);

    private static VisualIdentification identification(String name, String brand, Double confidence, List<String> keywords) {
        return new VisualIdentification(true, true, name, "video game", "Videojuegos Retro", brand, null,
                List.of(), List.of(), confidence, List.of(), keywords, true, "test-model");
    }

    @Test
    @DisplayName("Exact name ranks the right record first and ignores unrelated records")
    void ranksExactNameFirst() {
        List<CatalogMatch> matches = matcher.match(
                identification("Legend of Zelda Ocarina of Time", "Nintendo", 0.9, List.of("zelda", "n64")),
                List.of(MARIO, ZELDA, WATCH));
        assertThat(matches).isNotEmpty();
        assertThat(matches.get(0).candidate().collectibleId()).isEqualTo(1L);
        assertThat(matches).noneMatch(m -> m.candidate().collectibleId().equals(3L));
    }

    @Test
    @DisplayName("Accents and case do not prevent a match")
    void normalisesAccents() {
        assertThat(CatalogMatcher.tokens("Relojería CRONÓGRAFO")).containsExactly("relojeria", "cronografo");
    }

    @Test
    @DisplayName("Strong unambiguous match with open auction is available for bidding, never a direct sale")
    void openAuctionIsAvailableForBidding() {
        VisualIdentification id = identification("The Legend of Zelda Ocarina of Time", "Nintendo", 0.92, List.of());
        CommercialDecision decision = rules.decide(id, matcher.match(id, List.of(ZELDA, WATCH)));
        assertThat(decision.status()).isEqualTo(PurchaseStatus.AVAILABLE);
        assertThat(decision.action()).isEqualTo(SuggestedAction.PLACE_BID);
    }

    @Test
    @DisplayName("Registered record without open auction is unavailable")
    void registeredButNotOffered() {
        VisualIdentification id = identification("Super Mario 64", "Nintendo", 0.9, List.of());
        CommercialDecision decision = rules.decide(id, matcher.match(id, List.of(MARIO, WATCH)));
        assertThat(decision.status()).isEqualTo(PurchaseStatus.UNAVAILABLE);
        assertThat(decision.action()).isEqualTo(SuggestedAction.VIEW_RECORD);
    }

    @Test
    @DisplayName("Two similar records require the user to choose")
    void ambiguousMatchesRequireVerification() {
        CatalogCandidate zeldaCopy = new CatalogCandidate(4L, "The Legend of Zelda: Ocarina of Time",
                "Otra copia", "Videojuegos Retro", null, null, false);
        VisualIdentification id = identification("Legend of Zelda Ocarina of Time", null, 0.9, List.of());
        CommercialDecision decision = rules.decide(id, matcher.match(id, List.of(ZELDA, zeldaCopy)));
        assertThat(decision.status()).isEqualTo(PurchaseStatus.REQUIRES_VERIFICATION);
        assertThat(decision.reasonCode()).isEqualTo("AMBIGUOUS_MATCH");
    }

    @Test
    @DisplayName("No similar records means not in catalogue")
    void notInCatalogue() {
        VisualIdentification id = identification("Pokemon Charizard Base Set", "Wizards", 0.8, List.of("charizard"));
        CommercialDecision decision = rules.decide(id, matcher.match(id, List.of(ZELDA, WATCH)));
        assertThat(decision.status()).isEqualTo(PurchaseStatus.NOT_IN_CATALOG);
        assertThat(decision.action()).isEqualTo(SuggestedAction.REGISTER_ITEM);
    }

    @Test
    @DisplayName("Low confidence, no product, ordinary goods and unusable photos are handled explicitly")
    void edgeCases() {
        assertThat(rules.decide(identification("Zelda", null, 0.2, List.of()), List.of()).reasonCode()).isEqualTo("LOW_CONFIDENCE");
        VisualIdentification nothing = new VisualIdentification(false, false, null, null, null, null, null,
                List.of(), List.of(), null, List.of(), List.of(), true, "m");
        assertThat(rules.decide(nothing, List.of()).status()).isEqualTo(PurchaseStatus.UNSUPPORTED_PRODUCT);
        VisualIdentification mug = new VisualIdentification(true, false, "Coffee mug", "kitchenware", null, null, null,
                List.of(), List.of(), 0.9, List.of(), List.of(), true, "m");
        assertThat(rules.decide(mug, List.of()).reasonCode()).isEqualTo("NOT_A_COLLECTIBLE");
        VisualIdentification blurry = new VisualIdentification(false, false, null, null, null, null, null,
                List.of(), List.of(), null, List.of(), List.of(), false, "m");
        assertThat(rules.decide(blurry, List.of()).action()).isEqualTo(SuggestedAction.RETAKE_PHOTO);
    }

    @Test
    @DisplayName("Out-of-range confidence is discarded instead of trusted")
    void rejectsInvalidConfidence() {
        assertThat(identification("x", null, 4.0, List.of()).confidence()).isNull();
    }

    @Test
    @DisplayName("Image type comes from magic bytes, not the declared content type")
    void detectsImageSignature() {
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0, 0, 0, 0, 0, 0, 0};
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
        byte[] webp = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};
        byte[] svg = "<svg xmlns='x'></svg>".getBytes();
        assertThat(ImageSignature.detectMimeType(jpeg)).contains("image/jpeg");
        assertThat(ImageSignature.detectMimeType(png)).contains("image/png");
        assertThat(ImageSignature.detectMimeType(webp)).contains("image/webp");
        assertThat(ImageSignature.detectMimeType(svg)).isEmpty();
    }
}
