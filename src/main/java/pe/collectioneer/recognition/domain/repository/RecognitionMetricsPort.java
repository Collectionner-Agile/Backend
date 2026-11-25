package pe.collectioneer.recognition.domain.repository;

import pe.collectioneer.recognition.domain.model.MetricsRow;

import java.time.Instant;
import java.util.List;

public interface RecognitionMetricsPort {

    /** Analyses in [from, to) with their answer and review, oldest first, at most {@code limit}. */
    List<MetricsRow> findRows(Instant from, Instant to, int limit);
}
