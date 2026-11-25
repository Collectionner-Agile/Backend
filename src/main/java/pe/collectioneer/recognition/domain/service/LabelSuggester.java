package pe.collectioneer.recognition.domain.service;

import pe.collectioneer.recognition.domain.model.FeedbackVerdict;
import pe.collectioneer.recognition.domain.model.RecognitionAnalysis;
import pe.collectioneer.recognition.domain.model.RecognitionFeedback;

import java.util.Map;

/**
 * What a curator sees first: the label the evidence points to and where it comes from, strongest
 * signal first (the user's correction, the piece they chose or confirmed, the piece they published,
 * then the model's own guess). Same order as ml/collectioneer_ml/feedback.py.
 */
public final class LabelSuggester {

    public record Suggestion(String slug, String source) {
    }

    /** Why a photo is near the top of the queue. */
    public enum Priority {
        USER_SAID_WRONG, PUBLISHED_WITHOUT_ANSWER, LOW_CONFIDENCE, ROUTINE
    }

    public static final double LOW_CONFIDENCE = 0.6;

    private LabelSuggester() {
    }

    /**
     * @param pieceSlugs taxonomy slug of the pieces the analysis refers to (matched, chosen, published)
     */
    public static Suggestion suggest(RecognitionAnalysis analysis, RecognitionFeedback feedback, Map<Long, String> pieceSlugs) {
        if (feedback != null && feedback.verdict() == FeedbackVerdict.INCORRECT) {
            return new Suggestion(feedback.correctedCategorySlug(), "user_correction");
        }
        if (feedback != null && feedback.collectibleId() != null && pieceSlugs.get(feedback.collectibleId()) != null) {
            return new Suggestion(pieceSlugs.get(feedback.collectibleId()), "user_chose_piece");
        }
        if (feedback != null && feedback.verdict() == FeedbackVerdict.CORRECT) {
            String matched = analysis.matchedCollectibleId() == null ? null : pieceSlugs.get(analysis.matchedCollectibleId());
            return new Suggestion(matched != null ? matched : analysis.categorySlug(), "user_confirmed");
        }
        if (analysis.publishedCollectibleId() != null && pieceSlugs.get(analysis.publishedCollectibleId()) != null) {
            return new Suggestion(pieceSlugs.get(analysis.publishedCollectibleId()), "published_as");
        }
        return new Suggestion(analysis.categorySlug(), "model_prediction");
    }

    /** Must match the ORDER BY of the pending queue query. */
    public static Priority priority(RecognitionAnalysis analysis, RecognitionFeedback feedback) {
        if (feedback != null && feedback.verdict() == FeedbackVerdict.INCORRECT) return Priority.USER_SAID_WRONG;
        if (feedback == null && analysis.publishedCollectibleId() != null) return Priority.PUBLISHED_WITHOUT_ANSWER;
        if (analysis.confidence() == null || analysis.confidence() < LOW_CONFIDENCE) return Priority.LOW_CONFIDENCE;
        return Priority.ROUTINE;
    }
}
