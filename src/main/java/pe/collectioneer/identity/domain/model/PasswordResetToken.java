package pe.collectioneer.identity.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.time.Instant;

public class PasswordResetToken {

    private Long id;
    private Long userId;
    private String tokenHash;
    private Instant expiresAt;
    private boolean used;
    private Instant createdAt;

    public PasswordResetToken(Long id, Long userId, String tokenHash, Instant expiresAt, boolean used, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.used = used;
        this.createdAt = createdAt != null ? createdAt : Instant.now();
    }

    public static PasswordResetToken create(Long userId, String tokenHash, Instant expiresAt) {
        return new PasswordResetToken(null, userId, tokenHash, expiresAt, false, Instant.now());
    }

    public void markAsUsed() {
        if (this.used) {
            throw new BusinessRuleValidationException("El token de recuperación ya fue utilizado.", "TOKEN_ALREADY_USED");
        }
        if (Instant.now().isAfter(this.expiresAt)) {
            throw new BusinessRuleValidationException("El token de recuperación ha expirado.", "TOKEN_EXPIRED");
        }
        this.used = true;
    }

    public boolean isValid(Instant now) {
        return !used && now.isBefore(expiresAt);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public String getTokenHash() { return tokenHash; }
    public Instant getExpiresAt() { return expiresAt; }
    public boolean isUsed() { return used; }
    public Instant getCreatedAt() { return createdAt; }
}
