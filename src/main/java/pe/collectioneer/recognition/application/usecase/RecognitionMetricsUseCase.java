package pe.collectioneer.recognition.application.usecase;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import pe.collectioneer.recognition.application.dto.RecognitionMetricsResponse;
import pe.collectioneer.recognition.application.dto.RecognitionMetricsResponse.Bucket;
import pe.collectioneer.recognition.domain.model.MetricsRow;
import pe.collectioneer.recognition.domain.repository.RecognitionMetricsPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Plan phase 3.4: weekly quality figures from recorded analyses, user answers and curator
 * reviews. Failed vision calls are not recorded, so errors are not counted here; see the logs
 * (AI_* error codes) for those.
 */
@Service
public class RecognitionMetricsUseCase {

    public static final int MAX_WEEKS = 52;
    /** Rows aggregated per request; above it the response says {@code truncated}. */
    static final int MAX_ROWS = 200_000;

    private final RecognitionMetricsPort metrics;
    private final double inputUsdPerMillion;
    private final double outputUsdPerMillion;
    private final Clock clock;

    @Autowired
    public RecognitionMetricsUseCase(
            RecognitionMetricsPort metrics,
            @Value("${recognition.cost.input-usd-per-million:0}") double inputUsdPerMillion,
            @Value("${recognition.cost.output-usd-per-million:0}") double outputUsdPerMillion) {
        this(metrics, inputUsdPerMillion, outputUsdPerMillion, Clock.systemUTC());
    }

    RecognitionMetricsUseCase(RecognitionMetricsPort metrics, double inputUsdPerMillion, double outputUsdPerMillion, Clock clock) {
        this.metrics = metrics;
        this.inputUsdPerMillion = inputUsdPerMillion;
        this.outputUsdPerMillion = outputUsdPerMillion;
        this.clock = clock;
    }

    public RecognitionMetricsResponse execute(int weeks) {
        if (weeks < 1 || weeks > MAX_WEEKS) {
            throw new BusinessRuleValidationException("weeks debe estar entre 1 y " + MAX_WEEKS + ".", "INVALID_WEEKS");
        }
        LocalDate thisMonday = LocalDate.now(clock.withZone(ZoneOffset.UTC)).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Instant from = thisMonday.minusWeeks(weeks - 1L).atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant to = clock.instant().plus(1, ChronoUnit.SECONDS);
        List<MetricsRow> rows = metrics.findRows(from, to, MAX_ROWS);

        boolean costConfigured = inputUsdPerMillion > 0 || outputUsdPerMillion > 0;
        return new RecognitionMetricsResponse(
                from.toString(),
                to.toString(),
                rows.size() >= MAX_ROWS,
                costConfigured,
                bucket("all", rows, costConfigured),
                group(rows, row -> week(row.analyzedAt()), costConfigured, Comparator.naturalOrder()),
                group(rows, row -> row.categorySlug() == null ? "(none)" : row.categorySlug(), costConfigured,
                        Comparator.naturalOrder()),
                group(rows, row -> nullToDash(row.modelVersion()) + " · " + nullToDash(row.promptVersion())
                        + (row.visualModel() == null ? "" : " · " + row.visualModel()), costConfigured,
                        Comparator.naturalOrder()));
    }

    private List<Bucket> group(List<MetricsRow> rows, Function<MetricsRow, String> key, boolean costConfigured,
                               Comparator<String> order) {
        Map<String, List<MetricsRow>> groups = new TreeMap<>(order);
        for (MetricsRow row : rows) groups.computeIfAbsent(key.apply(row), k -> new ArrayList<>()).add(row);
        List<Bucket> result = new ArrayList<>();
        groups.forEach((k, v) -> result.add(bucket(k, v, costConfigured)));
        return result;
    }

    Bucket bucket(String key, List<MetricsRow> rows, boolean costConfigured) {
        int detected = 0, consented = 0, matched = 0, notInCatalog = 0, abstentions = 0, unsupported = 0;
        int answered = 0, correct = 0, incorrect = 0, accepted = 0, corrected = 0, discarded = 0;
        double confidenceSum = 0;
        int confidenceCount = 0;
        long inputTokens = 0, outputTokens = 0;
        List<Integer> latencies = new ArrayList<>();
        for (MetricsRow row : rows) {
            if (row.detected()) detected++;
            if (row.trainingConsent()) consented++;
            switch (row.purchaseStatus() == null ? "" : row.purchaseStatus()) {
                case "available", "unavailable" -> matched++;
                case "not_in_catalog" -> notInCatalog++;
                case "requires_verification" -> abstentions++;
                case "unsupported_product" -> unsupported++;
                default -> { }
            }
            if (row.verdict() != null) {
                answered++;
                if ("incorrect".equals(row.verdict())) incorrect++;
                else correct++;
            }
            if ("accepted".equals(row.reviewDecision())) accepted++;
            if ("corrected".equals(row.reviewDecision())) corrected++;
            if ("discarded".equals(row.reviewDecision())) discarded++;
            if (row.confidence() != null) {
                confidenceSum += row.confidence();
                confidenceCount++;
            }
            if (row.latencyMs() != null) latencies.add(row.latencyMs());
            if (row.inputTokens() != null) inputTokens += row.inputTokens();
            if (row.outputTokens() != null) outputTokens += row.outputTokens();
        }
        latencies.sort(Integer::compareTo);
        Double cost = costConfigured
                ? round(inputTokens / 1_000_000d * inputUsdPerMillion + outputTokens / 1_000_000d * outputUsdPerMillion, 4)
                : null;
        return new Bucket(key, rows.size(), detected, consented, matched, notInCatalog, abstentions, unsupported,
                ratio(abstentions, rows.size()), answered, correct, incorrect, ratio(correct, answered),
                accepted, corrected, discarded,
                confidenceCount == 0 ? null : round(confidenceSum / confidenceCount, 3),
                percentile(latencies, 0.50), percentile(latencies, 0.95),
                inputTokens, outputTokens, cost);
    }

    /** Nearest-rank percentile; null when there is no data. */
    static Integer percentile(List<Integer> sorted, double p) {
        if (sorted.isEmpty()) return null;
        int rank = (int) Math.ceil(p * sorted.size());
        return sorted.get(Math.max(0, Math.min(sorted.size() - 1, rank - 1)));
    }

    private static Double ratio(int part, int whole) {
        return whole == 0 ? null : round((double) part / whole, 3);
    }

    private static double round(double value, int decimals) {
        double factor = Math.pow(10, decimals);
        return Math.round(value * factor) / factor;
    }

    private static String week(Instant at) {
        return at.atZone(ZoneOffset.UTC).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString();
    }

    private static String nullToDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }
}
