package pe.collectioneer.recognition.domain.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.recognition.domain.model.CatalogCandidate;
import pe.collectioneer.recognition.domain.model.CatalogMatch;
import pe.collectioneer.recognition.domain.model.RecognitionThresholds;
import pe.collectioneer.recognition.domain.model.VisualIdentification;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecognitionThresholdsTest {

    /** Read and recorded under the same name: only the numbers decide here. */
    private static final String PIECE = "Omega Speedmaster";

    private static VisualIdentification identified(double confidence, String name) {
        return new VisualIdentification(true, true, name, "watch", null, null, null,
                List.of(), List.of(), confidence, List.of(), List.of(), true, "m");
    }

    private static CatalogMatch match(long id, double score) {
        return new CatalogMatch(new CatalogCandidate(id, PIECE, "", "c", null, 9L, true), score);
    }

    @Test
    @DisplayName("Defaults reproduce the original hand-set numbers")
    void defaults() {
        assertThat(RecognitionThresholds.DEFAULTS).isEqualTo(new RecognitionThresholds(0.40, 0.60, 0.15, 0.30));
        assertThat(new CommercialRules().decide(identified(0.9, PIECE), List.of(match(1, 0.7))).reasonCode()).isEqualTo("OPEN_AUCTION");
    }

    @Test
    @DisplayName("Configured thresholds change the decision without code changes")
    void configured() {
        CommercialRules strict = new CommercialRules(new RecognitionThresholds(0.5, 0.8, 0.2, 0.3));
        assertThat(strict.decide(identified(0.9, PIECE), List.of(match(1, 0.7))).reasonCode()).isEqualTo("WEAK_MATCH");
        assertThat(strict.decide(identified(0.45, PIECE), List.of(match(1, 0.9))).reasonCode()).isEqualTo("LOW_CONFIDENCE");
        assertThat(strict.decide(identified(0.9, PIECE), List.of(match(1, 0.9), match(2, 0.75))).reasonCode()).isEqualTo("AMBIGUOUS_MATCH");
        assertThat(strict.decide(identified(0.9, PIECE), List.of(match(1, 0.9), match(2, 0.65))).reasonCode()).isEqualTo("OPEN_AUCTION");
    }

    @Test
    @DisplayName("Ranking shows records below the minimum; matching does not")
    void rankIgnoresMinimum() {
        VisualIdentification omega = identified(0.9, "Omega Speedmaster Professional");
        List<CatalogCandidate> catalogue = List.of(
                new CatalogCandidate(1L, "Omega Speedmaster Professional", "", "Relojes", null, null, false),
                new CatalogCandidate(2L, "Omega Seamaster Diver", "", "Relojes", null, null, false));
        CatalogMatcher strict = new CatalogMatcher(0.85); // exact name scores 0.9, the other Omega 0.3
        assertThat(strict.match(omega, catalogue)).extracting(m -> m.candidate().collectibleId()).containsExactly(1L);
        assertThat(strict.rank(omega, catalogue, 5)).extracting(m -> m.candidate().collectibleId()).containsExactly(1L, 2L);
    }

    @Test
    @DisplayName("Thresholds must be probabilities and the listing minimum cannot exceed a strong match")
    void validation() {
        assertThatThrownBy(() -> new RecognitionThresholds(1.2, 0.6, 0.1, 0.3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RecognitionThresholds(0.4, 0.5, 0.1, 0.6)).isInstanceOf(IllegalArgumentException.class);
    }
}
