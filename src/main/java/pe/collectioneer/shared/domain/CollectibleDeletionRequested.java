package pe.collectioneer.shared.domain;

/**
 * Published inside the transaction that deletes a piece, before it goes; the piece is locked.
 * Listeners close whatever still waits for it.
 */
public record CollectibleDeletionRequested(Long collectibleId) {
}
