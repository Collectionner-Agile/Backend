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

/**
 * A high score only says that many words are shared. Naming a piece also needs both names to
 * agree. The records are real catalogue entries; the scans are written by hand.
 */
class NameAgreementTest {

    private static final CatalogCandidate PRO_CONTROLLER = new CatalogCandidate(53L,
            "Nintendo Switch Pro Controller The Legend of Zelda: Tears of the Kingdom Edition",
            """
                    Marca: Nintendo
                    Modelo: Nintendo Switch Pro Controller
                    Plataforma: Nintendo Switch
                    Edición: The Legend of Zelda: Tears of the Kingdom Edition
                    Empaque: in box
                    Color: black and white with gold accents""",
            "Consolas", null, null, false, "consola");
    private static final CatalogCandidate AMIIBO = new CatalogCandidate(51L, "Link (Rider) Amiibo",
            """
                    Marca: Nintendo
                    Modelo: Link (Rider)
                    Packaging: blister pack
                    Character: Link
                    Franchise: The Legend of Zelda
                    Brand: Nintendo""",
            "Figuras", null, null, false, "figura");
    private static final CatalogCandidate MASTER_SWORD = new CatalogCandidate(52L,
            "The Legend of Zelda Master Sword in Pedestal Replica",
            """
                    Marca: Nintendo
                    Color: silver
                    Material: metal""",
            "Memorabilia", null, null, false, "memorabilia");
    private static final List<CatalogCandidate> CATALOGUE = List.of(PRO_CONTROLLER, AMIIBO, MASTER_SWORD);

    private final CatalogMatcher matcher = new CatalogMatcher();
    private final CommercialRules rules = new CommercialRules();

    private static VisualIdentification scan(String slug, String name, String model, List<String> keywords,
                                             List<String> visibleText) {
        return new VisualIdentification(true, true, name, "collectible", slug, "Nintendo", model, visibleText,
                List.of(), 0.95, List.of(), keywords, true, "test-model");
    }

    /** The record is still offered first, but the person has to say whether it is the piece. */
    private void assertAsksToVerify(VisualIdentification scan, CatalogCandidate closest) {
        List<CatalogMatch> matches = matcher.match(scan, CATALOGUE);
        assertThat(matches).isNotEmpty();
        assertThat(matches.get(0).candidate()).isEqualTo(closest);
        assertThat(matches.get(0).score()).as("score alone would name it").isGreaterThanOrEqualTo(0.60);

        CommercialDecision decision = rules.decide(scan, matches);
        assertThat(decision.status()).isEqualTo(PurchaseStatus.REQUIRES_VERIFICATION);
        assertThat(decision.action()).isEqualTo(SuggestedAction.REVIEW_MATCHES);
        assertThat(decision.reasonCode()).isEqualTo("WEAK_MATCH");
    }

    private void assertNames(VisualIdentification scan, CatalogCandidate piece) {
        List<CatalogMatch> matches = matcher.match(scan, CATALOGUE);
        assertThat(matches).isNotEmpty();
        assertThat(matches.get(0).candidate()).isEqualTo(piece);
        assertThat(rules.decide(scan, matches).reasonCode()).isEqualTo("NOT_OFFERED");
    }

    @Test
    @DisplayName("Joy-Con from another Zelda game is not named as the Pro Controller")
    void joyConShortAnswer() {
        assertAsksToVerify(scan("consola",
                "Nintendo Switch Joy-Con Controller The Legend of Zelda: Skyward Sword HD Edition", "Joy-Con",
                List.of(), List.of()), PRO_CONTROLLER);
    }

    @Test
    @DisplayName("Joy-Con is not named as the Pro Controller when the model reads more of it")
    void joyConRichAnswer() {
        assertAsksToVerify(scan("consola",
                "Nintendo Switch Joy-Con The Legend of Zelda: Skyward Sword HD Edition", "Joy-Con",
                List.of("nintendo switch", "joy-con", "controller", "zelda", "skyward sword", "limited edition"),
                List.of("Nintendo Switch", "The Legend of Zelda", "Skyward Sword HD", "Joy-Con (L)/(R)")),
                PRO_CONTROLLER);
    }

    @Test
    @DisplayName("A plain Pro Controller is not named as the Zelda edition")
    void plainController() {
        assertAsksToVerify(scan("consola", "Nintendo Switch Pro Controller", "Pro Controller",
                List.of(), List.of("Nintendo Switch")), PRO_CONTROLLER);
    }

    @Test
    @DisplayName("Another special edition is not named as the Zelda edition")
    void otherEdition() {
        assertAsksToVerify(scan("consola", "Nintendo Switch Pro Controller Xenoblade Chronicles 2 Edition",
                "Pro Controller", List.of(), List.of("Nintendo Switch")), PRO_CONTROLLER);
    }

    @Test
    @DisplayName("A name too vague to tell editions apart asks the person")
    void vagueEdition() {
        assertAsksToVerify(scan("consola", "Nintendo Switch Pro Controller Zelda Edition", "Pro Controller",
                List.of(), List.of("Nintendo Switch")), PRO_CONTROLLER);
    }

    @Test
    @DisplayName("In a three-word name, one different word is enough to ask")
    void sameSeriesAnotherTitle() {
        CatalogCandidate mario64 = new CatalogCandidate(2L, "Super Mario 64", "Cartucho original",
                "Videojuegos", null, null, false, "videojuego");
        VisualIdentification scan = scan("videojuego", "Super Mario World", null, List.of(), List.of());
        List<CatalogMatch> matches = matcher.match(scan, List.of(mario64));

        assertThat(matches).singleElement().satisfies(m -> assertThat(m.score()).isGreaterThanOrEqualTo(0.60));
        assertThat(rules.decide(scan, matches).reasonCode()).isEqualTo("WEAK_MATCH");
    }

    @Test
    @DisplayName("The piece read in full is named")
    void fullName() {
        assertNames(scan("consola",
                "Nintendo Switch Pro Controller The Legend of Zelda: Tears of the Kingdom Edition", "Pro Controller",
                List.of("zelda", "controller", "nintendo switch"),
                List.of("The Legend of Zelda", "Tears of the Kingdom")), PRO_CONTROLLER);
    }

    @Test
    @DisplayName("A shorter reading that keeps the distinctive words is still named")
    void shorterReading() {
        assertNames(scan("consola", "Nintendo Switch Pro Controller - Tears of the Kingdom", "Pro Controller",
                List.of("zelda"), List.of()), PRO_CONTROLLER);
    }

    @Test
    @DisplayName("A short record name read exactly is named")
    void shortRecordName() {
        assertNames(scan("figura", "Link (Rider) Amiibo", null, List.of(), List.of()), AMIIBO);
    }

    @Test
    @DisplayName("Extra words that the record's description also has do not count against it")
    void wordsCoveredByDescription() {
        assertNames(scan("figura", "The Legend of Zelda Link (Rider) Amiibo", "Link (Rider)",
                List.of("amiibo"), List.of()), AMIIBO);
    }

    @Test
    @DisplayName("Words of the record may be read outside the product name")
    void recordWordsFromOtherFields() {
        assertNames(scan("memorabilia", "Master Sword Replica", null,
                List.of("legend of zelda", "pedestal"), List.of()), MASTER_SWORD);
    }

    @Test
    @DisplayName("Without a product name there is nothing to agree with, so the person decides")
    void noProductName() {
        assertAsksToVerify(scan("consola", null, "Pro Controller", List.of(),
                List.of("Nintendo Switch Pro Controller", "The Legend of Zelda", "Tears of the Kingdom")),
                PRO_CONTROLLER);
    }
}
