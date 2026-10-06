package pe.collectioneer.identity.domain.repository;

import pe.collectioneer.identity.domain.model.PasswordResetToken;

import java.util.Optional;

public interface PasswordResetTokenRepositoryPort {
    PasswordResetToken save(PasswordResetToken token);
    Optional<PasswordResetToken> findByTokenHash(String tokenHash);
    void invalidateAllTokensForUser(Long userId);
}
