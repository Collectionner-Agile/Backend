package pe.collectioneer.recognition.domain.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.recognition.domain.model.CatalogCandidate;
import pe.collectioneer.recognition.domain.model.CatalogMatch;
import pe.collectioneer.recognition.domain.model.MatchWeights;
import pe.collectioneer.recognition.domain.model.VisualIdentification;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HybridCatalogMatcherTest {

    private static final CatalogCandidate SPEEDMASTER = new CatalogCandidate(1L, "Omega Speedmaster Professional",
            "Cronografo manual", "Relojes", null, null, false, "reloj");
    private static final CatalogCandidate SEAMASTER = new CatalogCandidate(2L, "Omega Seamaster Diver",
            "Reloj de buceo", "Relojes", null, null, false, "reloj");
    /** Shares no word with what the model read: only a visual match can find it. */
    private static final CatalogCandidate MOONWATCH = new CatalogCandidate(3L, "Moonwatch 1969 Apollo",
            "", "Relojes", null, null, false, "reloj");
    private static final List<CatalogCandidate> CATALOGUE = List.of(SPEEDMASTER, SEAMASTER, MOONWATCH);

    private static VisualIdentification read(String name) {
        return new VisualIdentification(true, true, name, "watch", "reloj", null, null,
                List.of(), List.of(), 0.9, List.of(), List.of(), true, "m");
    }

    private final CatalogMatcher matcher = new CatalogMatcher(0.30, new MatchWeights(0.5, 0.4, 0.1));

    @Test
    @DisplayName("Without visual similarities the score is the text-only one, to the last digit")
    void textOnlyUnchanged() {
        VisualIdentification omega = read("Omega Speedmaster");
        List<CatalogMatch> hybridOff = matcher.rank(omega, CATALOGUE, Map.of(), 5);
        List<CatalogMatch> original = new CatalogMatcher().rank(omega, CATALOGUE, 5);
        assertThat(hybridOff).extracting(CatalogMatch::score).containsExactlyElementsOf(
                original.stream().map(CatalogMatch::score).toList());
        assertThat(hybridOff.get(0).signals().visual()).isNull();
        assertThat(hybridOff.get(0).signals().category()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("A piece the text never names is found by how its photos look")
    void visualOnlyMatch() {
        VisualIdentification unreadable = read("Omega");
        assertThat(matcher.match(unreadable, CATALOGUE)).extracting(m -> m.candidate().collectibleId())
                .doesNotContain(3L);

        List<CatalogMatch> hybrid = matcher.match(unreadable, CATALOGUE, Map.of(3L, 0.95));
        assertThat(hybrid.get(0).candidate().collectibleId()).isEqualTo(3L);
        // 0.5 · 0.95 + 0.4 · 0 + 0.1 · 1
        assertThat(hybrid.get(0).score()).isEqualTo(0.575);
        assertThat(hybrid.get(0).signals().visual()).isEqualTo(0.95);
        assertThat(hybrid.get(0).signals().lexical()).isZero();
    }

    @Test
    @DisplayName("Visual similarity separates two records the text cannot tell apart")
    void visualBreaksTextTie() {
        VisualIdentification omega = read("Omega");
        Optional<CatalogMatch> textBest = matcher.match(omega, CATALOGUE).stream().findFirst();
        assertThat(textBest).isPresent();
        double textMargin = matcher.rank(omega, CATALOGUE, 2).get(0).score() - matcher.rank(omega, CATALOGUE, 2).get(1).score();

        List<CatalogMatch> hybrid = matcher.rank(omega, CATALOGUE, Map.of(2L, 0.9, 1L, 0.4), 3);
        assertThat(hybrid.get(0).candidate().collectibleId()).isEqualTo(2L);
        assertThat(hybrid.get(0).score() - hybrid.get(1).score()).isGreaterThan(textMargin);
    }

    @Test
    @DisplayName("Records missing from the neighbours count as visually unrelated (0), not unknown")
    void absentNeighbourIsZero() {
        List<CatalogMatch> hybrid = matcher.rank(read("Omega Speedmaster Professional"), CATALOGUE, Map.of(3L, 0.5), 3);
        CatalogMatch speedmaster = hybrid.stream().filter(m -> m.candidate().collectibleId() == 1L).findFirst().orElseThrow();
        assertThat(speedmaster.signals().visual()).isZero();
        assertThat(speedmaster.signals().lexical()).isEqualTo(1.0);
        assertThat(speedmaster.score()).isEqualTo(0.5);
    }

    @Test
    @DisplayName("Negative similarities do not subtract, and lexical-only weights ignore visual input")
    void edgeCases() {
        List<CatalogMatch> negative = matcher.rank(read("Omega Speedmaster Professional"), CATALOGUE, Map.of(1L, -0.4), 1);
        assertThat(negative.get(0).signals().visual()).isZero();

        CatalogMatcher textOnly = new CatalogMatcher(0.30, MatchWeights.LEXICAL_ONLY);
        CatalogMatch moonwatch = textOnly.rank(read("Omega"), CATALOGUE, Map.of(3L, 0.99), 3).stream()
                .filter(m -> m.candidate().collectibleId() == 3L).findFirst().orElseThrow();
        assertThat(moonwatch.signals().visual()).isNull();
        assertThat(moonwatch.score()).isEqualTo(0.1); // category only, as before phase 4
    }

    @Test
    @DisplayName("Weights must be non-negative and add up to 1 so scores keep the threshold scale")
    void weightsValidation() {
        assertThatThrownBy(() -> new MatchWeights(0.5, 0.5, 0.1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MatchWeights(-0.1, 1.0, 0.1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(MatchWeights.LEXICAL_ONLY.usesVisual()).isFalse();
        assertThat(MatchWeights.PROVISIONAL_HYBRID.usesVisual()).isTrue();
    }
}
