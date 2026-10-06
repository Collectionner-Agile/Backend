package pe.collectioneer.identity.infrastructure.persistence;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.domain.model.PasswordResetToken;
import pe.collectioneer.identity.domain.repository.PasswordResetTokenRepositoryPort;

import java.util.Optional;

@Component
public class PasswordResetTokenRepositoryAdapter implements PasswordResetTokenRepositoryPort {

    private final SpringDataPasswordResetTokenRepository springDataRepo;

    public PasswordResetTokenRepositoryAdapter(SpringDataPasswordResetTokenRepository springDataRepo) {
        this.springDataRepo = springDataRepo;
    }

    @Override
    public PasswordResetToken save(PasswordResetToken token) {
        PasswordResetTokenJpaEntity entity = toEntity(token);
        PasswordResetTokenJpaEntity saved = springDataRepo.save(entity);
        return toDomain(saved);
    }

    @Override
    public Optional<PasswordResetToken> findByTokenHash(String tokenHash) {
        return springDataRepo.findByTokenHash(tokenHash).map(this::toDomain);
    }

    @Override
    @Transactional
    public void invalidateAllTokensForUser(Long userId) {
        springDataRepo.invalidateAllTokensForUser(userId);
    }

    private PasswordResetTokenJpaEntity toEntity(PasswordResetToken domain) {
        return new PasswordResetTokenJpaEntity(
                domain.getId(),
                domain.getUserId(),
                domain.getTokenHash(),
                domain.getExpiresAt(),
                domain.isUsed(),
                domain.getCreatedAt()
        );
    }

    private PasswordResetToken toDomain(PasswordResetTokenJpaEntity entity) {
        return new PasswordResetToken(
                entity.getId(),
                entity.getUserId(),
                entity.getTokenHash(),
                entity.getExpiresAt(),
                entity.isUsed(),
                entity.getCreatedAt()
        );
    }
}
