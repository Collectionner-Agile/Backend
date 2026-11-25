package pe.collectioneer.shared.domain;

import java.time.Instant;

/**
 * A password reset code was issued and committed; the e-mail module delivers it. The raw code
 * exists only in memory here (the database keeps its hash), so {@link #toString()} hides it.
 */
public record PasswordResetRequested(
        Long userId,
        String email,
        String username,
        String name,
        String token,
        Instant expiresAt
) {
    @Override
    public String toString() {
        return "PasswordResetRequested[userId=" + userId + ", expiresAt=" + expiresAt + "]";
    }
}
