package pe.collectioneer.recognition.domain.repository;

import pe.collectioneer.recognition.domain.model.AnalysisPage;
import pe.collectioneer.recognition.domain.model.RecognitionReview;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The curation queue over consented training photos. */
public interface RecognitionReviewPort {

    /**
     * Analyses with a stored photo and no review yet, most useful first: the user said it was
     * wrong, then published without answering, then low confidence, then the rest; oldest first.
     */
    AnalysisPage findPending(int page, int size);

    /** Reviewed analyses, most recently reviewed first. */
    AnalysisPage findReviewed(int page, int size);

    Map<UUID, RecognitionReview> findAll(Collection<UUID> analysisIds);

    Optional<RecognitionReview> find(UUID analysisId);

    /** Inserts or replaces the review of the analysis. */
    void save(RecognitionReview review);
}
