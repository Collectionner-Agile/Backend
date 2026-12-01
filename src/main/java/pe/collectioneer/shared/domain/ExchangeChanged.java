package pe.collectioneer.shared.domain;

/**
 * An exchange was proposed or moved forward (published inside its transaction; listeners act after
 * commit). The names are those of the pieces when it was proposed.
 */
public record ExchangeChanged(
        Kind kind,
        Long exchangeId,
        Long proposerId,
        Long recipientId,
        String offeredName,
        String requestedName
) {
    public enum Kind {
        PROPOSED,
        ACCEPTED,
        REJECTED,
        /** The proposer cancelled it. */
        WITHDRAWN,
        /** The requested piece went to someone else or was deleted. */
        PIECE_UNAVAILABLE,
        /** The proposer deleted their account. */
        PROPOSER_LEFT,
        /** The recipient deleted their account. */
        RECIPIENT_LEFT
    }
}
