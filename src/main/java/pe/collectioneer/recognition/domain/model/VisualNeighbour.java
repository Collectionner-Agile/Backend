package pe.collectioneer.recognition.domain.model;

/** A catalogue photo close to the query photo: cosine similarity in [-1, 1], 1 = same direction. */
public record VisualNeighbour(long collectibleId, long mediaAssetId, double similarity) {
}
