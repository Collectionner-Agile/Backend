package pe.collectioneer.exchange.infrastructure.persistence;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "exchanges")
public class ExchangeJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "proposer_id", nullable = false)
    private Long proposerId;

    @Column(name = "recipient_id", nullable = false)
    private Long recipientId;

    @Column(name = "offered_collectible_id", nullable = false)
    private Long offeredCollectibleId;

    @Column(name = "requested_collectible_id", nullable = false)
    private Long requestedCollectibleId;

    @Column(name = "offered_name", nullable = false)
    private String offeredName;

    @Column(name = "requested_name", nullable = false)
    private String requestedName;

    @Column(name = "message", length = 500)
    private String message;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    protected ExchangeJpaEntity() {
    }

    ExchangeJpaEntity(Long id, Long proposerId, Long recipientId, Long offeredCollectibleId,
                      Long requestedCollectibleId, String offeredName, String requestedName, String message,
                      String status, Instant createdAt, Instant updatedAt, Instant resolvedAt, Long version) {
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

    public Long getId() { return id; }
    public Long getProposerId() { return proposerId; }
    public Long getRecipientId() { return recipientId; }
    public Long getOfferedCollectibleId() { return offeredCollectibleId; }
    public Long getRequestedCollectibleId() { return requestedCollectibleId; }
    public String getOfferedName() { return offeredName; }
    public String getRequestedName() { return requestedName; }
    public String getMessage() { return message; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getResolvedAt() { return resolvedAt; }
    public Long getVersion() { return version; }
}
