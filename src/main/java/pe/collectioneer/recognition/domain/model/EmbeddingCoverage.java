package pe.collectioneer.recognition.domain.model;

import java.util.List;

/**
 * Indexing progress of catalogue photos for one embedding model (plan phase 4.3: done when every
 * embeddable photo has a vector).
 *
 * @param photos       catalogue photos attached to a piece
 * @param queued       photos with a row for this model (the rest have not been seen yet)
 * @param done         photos with a vector
 * @param pending      waiting or retrying
 * @param failed       gave up after the maximum attempts (retry from the admin API)
 * @param skipped      not embeddable: not an uploaded image, or a type the model does not take
 * @param recentErrors last distinct errors, newest first, for the admin
 */
public record EmbeddingCoverage(
        String model,
        long photos,
        long queued,
        long done,
        long pending,
        long failed,
        long skipped,
        List<String> recentErrors
) {
    /** Share of embeddable photos (all minus skipped) that have a vector; null with none. */
    public Double ratio() {
        long embeddable = photos - skipped;
        return embeddable <= 0 ? null : Math.round(1000d * done / embeddable) / 1000d;
    }
}
