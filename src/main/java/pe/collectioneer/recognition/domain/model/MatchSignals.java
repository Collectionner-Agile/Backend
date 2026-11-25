package pe.collectioneer.recognition.domain.model;

/**
 * The parts of a match score, kept so evaluation can re-weight them offline (ml/tune_hybrid.py).
 *
 * @param visual   cosine similarity between the photo and the piece's closest catalogue photo,
 *                 0 when the piece was not among the visual neighbours, null when visual search
 *                 did not run for this photo
 * @param lexical  word overlap between what the vision model read and the record, in [0, 1]
 * @param category 1 when the record is in the category the model chose, else 0
 */
public record MatchSignals(Double visual, double lexical, double category) {
}
