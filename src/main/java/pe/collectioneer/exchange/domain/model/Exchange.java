package pe.collectioneer.exchange.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.ResourceConflictException;
import pe.collectioneer.shared.domain.UnauthorizedOperationException;

import java.time.Instant;

/**
 * One collector offers an own piece for another collector's piece (HU07).
 *
 * <pre>
 * PENDING --accept (recipient)--> ACCEPTED    the pieces swap owners
 *    +----reject (recipient)----> REJECTED
 *    +----cancel (proposer, or it can no longer happen)--> CANCELLED
 * </pre>
 *
 * Only the offered piece is committed while pending, so nobody can lock someone else's piece by
 * asking for it. The names are those of the pieces when it was proposed.
 */
public class Exchange {

    public static final int MAX_MESSAGE_LENGTH = 500;

    private Long id;
    private final Long proposerId;
    private final Long recipientId;
    private final Long offeredCollectibleId;
    private final Long requestedCollectibleId;
    private final String offeredName;
    private final String requestedName;
    private final String message;
    private ExchangeStatus status;
    private final Instant createdAt;
    private Instant updatedAt;
    private Instant resolvedAt;
    private final Long version;

    /** Rebuilds a stored exchange. */
    public Exchange(Long id, Long proposerId, Long recipientId, Long offeredCollectibleId, Long requestedCollectibleId,
                    String offeredName, String requestedName, String message, ExchangeStatus status,
                    Instant createdAt, Instant updatedAt, Instant resolvedAt, Long version) {
        this.id = id;
        this.proposerId = proposerId;
        this.recipientId = recipientId;
        this.offeredCollectibleId = offeredCollectibleId;
        this.requestedCollectibleId = requestedCollectibleId;
        this.offeredName = offeredName;
        this.requestedName = requestedName;
        this.message = message;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.resolvedAt = resolvedAt;
        this.version = version;
    }

    /** The caller has already checked who owns each piece and that both are free. */
    public static Exchange propose(Long proposerId, Long recipientId, Long offeredCollectibleId, String offeredName,
                                   Long requestedCollectibleId, String requestedName, String message, Instant now) {
        String text = message == null || message.isBlank() ? null : message.trim();
        if (text != null && text.length() > MAX_MESSAGE_LENGTH) {
            throw new BusinessRuleValidationException(
                    "El mensaje admite hasta " + MAX_MESSAGE_LENGTH + " caracteres.", "INVALID_EXCHANGE_MESSAGE");
        }
        return new Exchange(null, proposerId, recipientId, offeredCollectibleId, requestedCollectibleId,
                offeredName, requestedName, text, ExchangeStatus.PENDING, now, now, null, null);
    }

    /** HU07 scenario 1. */
    public void accept(Long userId, Instant now) {
        requireRecipient(userId);
        resolve(ExchangeStatus.ACCEPTED, now);
    }

    /** HU07 scenario 2. */
    public void reject(Long userId, Instant now) {
        requireRecipient(userId);
        resolve(ExchangeStatus.REJECTED, now);
    }

    public void cancel(Long userId, Instant now) {
        if (!proposerId.equals(userId)) {
            throw new UnauthorizedOperationException("Solo quien propuso el intercambio puede cancelarlo.");
        }
        resolve(ExchangeStatus.CANCELLED, now);
    }

    /** Ends a pending exchange that can no longer happen: a piece or an account is gone. */
    public void forceCancel(Instant now) {
        resolve(ExchangeStatus.CANCELLED, now);
    }

    public boolean isPending() {
        return status == ExchangeStatus.PENDING;
    }

    public boolean involves(Long userId) {
        return userId != null && (userId.equals(proposerId) || userId.equals(recipientId));
    }

    private void requireRecipient(Long userId) {
        if (!recipientId.equals(userId)) {
            throw new UnauthorizedOperationException("Solo quien recibió la propuesta puede responderla.");
        }
    }

    private void resolve(ExchangeStatus outcome, Instant now) {
        if (!isPending()) {
            throw new ResourceConflictException("Este intercambio ya no está pendiente.", "EXCHANGE_NOT_PENDING");
        }
        status = outcome;
        resolvedAt = now;
        updatedAt = now;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getProposerId() { return proposerId; }
    public Long getRecipientId() { return recipientId; }
    public Long getOfferedCollectibleId() { return offeredCollectibleId; }
    public Long getRequestedCollectibleId() { return requestedCollectibleId; }
    public String getOfferedName() { return offeredName; }
    public String getRequestedName() { return requestedName; }
    public String getMessage() { return message; }
    public ExchangeStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getResolvedAt() { return resolvedAt; }
    public Long getVersion() { return version; }
}
