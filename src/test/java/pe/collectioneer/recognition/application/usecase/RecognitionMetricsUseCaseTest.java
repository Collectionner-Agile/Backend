package pe.collectioneer.recognition.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.recognition.application.dto.RecognitionMetricsResponse;
import pe.collectioneer.recognition.domain.model.MetricsRow;
import pe.collectioneer.recognition.domain.repository.RecognitionMetricsPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecognitionMetricsUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-11-25T12:00:00Z"); // a Wednesday

    private static MetricsRow row(String at, String slug, String status, Double confidence, Integer latency,
                                  String verdict, String review) {
        return new MetricsRow(Instant.parse(at), slug, status, confidence, latency, 1000, 100, "gemini-x", "v1",
                review != null, true, verdict, review);
    }

    private final List<MetricsRow> rows = List.of(
            row("2026-11-17T10:00:00Z", "reloj", "available", 0.9, 1000, "correct", "accepted"),
            row("2026-11-18T10:00:00Z", "reloj", "requires_verification", 0.3, 3000, "incorrect", "corrected"),
            row("2026-11-24T10:00:00Z", "consola", "not_in_catalog", 0.8, 2000, null, null),
            row("2026-11-25T09:00:00Z", null, "unsupported_product", null, null, "chose_match", "discarded"));

    private RecognitionMetricsUseCase useCase(double inputPrice) {
        RecognitionMetricsPort port = (from, to, limit) -> rows.stream()
                .filter(r -> !r.analyzedAt().isBefore(from) && r.analyzedAt().isBefore(to)).toList();
        return new RecognitionMetricsUseCase(port, inputPrice, 0, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("Totals, rates and latency percentiles")
    void totals() {
        RecognitionMetricsResponse.Bucket all = useCase(0).execute(2).totals();
        assertThat(all.analyses()).isEqualTo(4);
        assertThat(all.matched()).isEqualTo(1);
        assertThat(all.notInCatalog()).isEqualTo(1);
        assertThat(all.abstentions()).isEqualTo(1);
        assertThat(all.unsupported()).isEqualTo(1);
        assertThat(all.abstentionRate()).isEqualTo(0.25);
        assertThat(all.answered()).isEqualTo(3);
        assertThat(all.userCorrect()).isEqualTo(2);
        assertThat(all.userAccuracy()).isEqualTo(0.667);
        assertThat(all.reviewsAccepted() + all.reviewsCorrected() + all.reviewsDiscarded()).isEqualTo(3);
        assertThat(all.meanConfidence()).isEqualTo(0.667);
        assertThat(all.latencyP50Ms()).isEqualTo(2000);
        assertThat(all.latencyP95Ms()).isEqualTo(3000);
        assertThat(all.estimatedCostUsd()).isNull();
    }

    @Test
    @DisplayName("Grouped by ISO week (Monday), category and model/prompt; cost only when priced")
    void groups() {
        RecognitionMetricsResponse response = useCase(2.0).execute(2);
        assertThat(response.weeks()).extracting(RecognitionMetricsResponse.Bucket::key).containsExactly("2026-11-16", "2026-11-23");
        assertThat(response.categories()).extracting(RecognitionMetricsResponse.Bucket::key).containsExactly("(none)", "consola", "reloj");
        assertThat(response.versions()).extracting(RecognitionMetricsResponse.Bucket::key).containsExactly("gemini-x · v1");
        assertThat(response.costConfigured()).isTrue();
        assertThat(response.totals().estimatedCostUsd()).isEqualTo(0.008);
        assertThat(useCase(0).execute(1).weeks()).extracting(RecognitionMetricsResponse.Bucket::key).containsExactly("2026-11-23");
    }

    @Test
    @DisplayName("The window is bounded")
    void bounds() {
        assertThatThrownBy(() -> useCase(0).execute(0)).isInstanceOf(BusinessRuleValidationException.class);
        assertThatThrownBy(() -> useCase(0).execute(53)).isInstanceOf(BusinessRuleValidationException.class);
        assertThat(RecognitionMetricsUseCase.percentile(List.of(), 0.5)).isNull();
    }
}
