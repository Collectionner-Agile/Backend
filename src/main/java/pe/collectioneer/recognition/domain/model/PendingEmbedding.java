package pe.collectioneer.recognition.domain.model;

/** A catalogue photo the indexer claimed: row of media_embeddings and the attempt it is on (1-based). */
public record PendingEmbedding(long id, long mediaAssetId, int attempt) {
}
