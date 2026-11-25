package pe.collectioneer.recognition.domain.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.recognition.domain.model.FeedbackVerdict;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionFeedback;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class LabelSuggesterTest {

    private static final UUID ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-11-25T10:00:00Z");

    private static RecognitionAnalysis analysis(Double confidence, Long matched, Long published, String slug) {
        return new RecognitionAnalysis(ID, 1L, true, "x", "x", "x", null, null, confidence, matched, "unavailable",
                "m", true, published, NOW, slug);
    }

    private static RecognitionFeedback feedback(FeedbackVerdict verdict, Long piece, String correctedSlug) {
        return new RecognitionFeedback(ID, verdict, piece, null, correctedSlug == null ? null : "texto", false, NOW, correctedSlug);
    }

    @Test
    @DisplayName("Strongest evidence first: correction, chosen piece, confirmation, publication, model")
    void suggestionOrder() {
        Map<Long, String> slugs = Map.of(10L, "reloj", 20L, "consola", 30L, "figura");
        assertThat(LabelSuggester.suggest(analysis(0.9, 10L, 30L, "videojuego"), feedback(FeedbackVerdict.INCORRECT, null, "memorabilia"), slugs))
                .isEqualTo(new LabelSuggester.Suggestion("memorabilia", "user_correction"));
        assertThat(LabelSuggester.suggest(analysis(0.9, 10L, null, "videojuego"), feedback(FeedbackVerdict.CHOSE_MATCH, 20L, null), slugs))
                .isEqualTo(new LabelSuggester.Suggestion("consola", "user_chose_piece"));
        assertThat(LabelSuggester.suggest(analysis(0.9, 10L, null, "videojuego"), feedback(FeedbackVerdict.CORRECT, null, null), slugs))
                .isEqualTo(new LabelSuggester.Suggestion("reloj", "user_confirmed"));
        assertThat(LabelSuggester.suggest(analysis(0.9, null, 30L, "videojuego"), null, slugs))
                .isEqualTo(new LabelSuggester.Suggestion("figura", "published_as"));
        assertThat(LabelSuggester.suggest(analysis(0.9, null, null, "videojuego"), null, slugs))
                .isEqualTo(new LabelSuggester.Suggestion("videojuego", "model_prediction"));
    }

    @Test
    @DisplayName("Queue priority: said wrong, published without answer, low confidence, routine")
    void priorities() {
        assertThat(LabelSuggester.priority(analysis(0.95, null, null, null), feedback(FeedbackVerdict.INCORRECT, null, null)))
                .isEqualTo(LabelSuggester.Priority.USER_SAID_WRONG);
        assertThat(LabelSuggester.priority(analysis(0.95, null, 5L, null), null))
                .isEqualTo(LabelSuggester.Priority.PUBLISHED_WITHOUT_ANSWER);
        assertThat(LabelSuggester.priority(analysis(0.3, null, null, null), null))
                .isEqualTo(LabelSuggester.Priority.LOW_CONFIDENCE);
        assertThat(LabelSuggester.priority(analysis(null, null, null, null), feedback(FeedbackVerdict.CORRECT, null, null)))
                .isEqualTo(LabelSuggester.Priority.LOW_CONFIDENCE);
        assertThat(LabelSuggester.priority(analysis(0.95, null, null, null), feedback(FeedbackVerdict.CORRECT, null, null)))
                .isEqualTo(LabelSuggester.Priority.ROUTINE);
    }
}
