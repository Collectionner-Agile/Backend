package pe.collectioneer.recognition.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecognitionFeedbackTest {

    private static RecognitionFeedback feedback(FeedbackVerdict verdict, Long collectibleId, String name, String category) {
        return new RecognitionFeedback(UUID.randomUUID(), verdict, collectibleId, name, category, false, Instant.now());
    }

    @Test
    @DisplayName("Wire values round-trip and unknown values are rejected")
    void wireValues() {
        for (FeedbackVerdict verdict : FeedbackVerdict.values()) {
            assertThat(FeedbackVerdict.fromWire(verdict.wire())).contains(verdict);
        }
        assertThat(FeedbackVerdict.fromWire("CORRECT")).isEmpty();
        assertThat(FeedbackVerdict.fromWire(null)).isEmpty();
    }

    @Test
    @DisplayName("Corrections are trimmed and blanks become null")
    void correctionsAreCleaned() {
        RecognitionFeedback f = feedback(FeedbackVerdict.INCORRECT, null, "  Game Boy Color ", "   ");
        assertThat(f.correctedName()).isEqualTo("Game Boy Color");
        assertThat(f.correctedCategory()).isNull();
    }

    @Test
    @DisplayName("Choosing a match needs the chosen piece")
    void choseMatchNeedsCollectible() {
        assertThatThrownBy(() -> feedback(FeedbackVerdict.CHOSE_MATCH, null, null, null))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "FEEDBACK_COLLECTIBLE_REQUIRED");
    }

    @Test
    @DisplayName("Only an incorrect verdict carries corrections, and they have a length limit")
    void correctionRules() {
        assertThatThrownBy(() -> feedback(FeedbackVerdict.CORRECT, null, "Otra", null))
                .hasFieldOrPropertyWithValue("errorCode", "FEEDBACK_CORRECTION_NOT_ALLOWED");
        String tooLong = "x".repeat(RecognitionFeedback.MAX_NAME_LENGTH + 1);
        assertThatThrownBy(() -> feedback(FeedbackVerdict.INCORRECT, null, tooLong, null))
                .hasFieldOrPropertyWithValue("errorCode", "FEEDBACK_FIELD_TOO_LONG");
    }
}
