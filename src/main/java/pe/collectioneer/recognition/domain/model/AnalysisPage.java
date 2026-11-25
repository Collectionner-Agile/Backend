package pe.collectioneer.recognition.domain.model;

import java.util.List;

/** One page of a user's analyses, newest first. */
public record AnalysisPage(List<RecognitionAnalysis> items, boolean hasMore) {
}
