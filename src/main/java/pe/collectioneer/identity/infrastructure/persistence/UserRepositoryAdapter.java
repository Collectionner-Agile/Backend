package pe.collectioneer.identity.infrastructure.persistence;

import org.springframework.stereotype.Component;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.model.UserRole;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;

import java.util.Optional;

@Component
public class UserRepositoryAdapter implements UserRepositoryPort {

    private final SpringDataUserRepository springDataRepo;

    public UserRepositoryAdapter(SpringDataUserRepository springDataRepo) {
        this.springDataRepo = springDataRepo;
    }

    @Override
    public UserAccount save(UserAccount userAccount) {
        UserJpaEntity entity = toEntity(userAccount);
        UserJpaEntity saved = springDataRepo.save(entity);
        return toDomain(saved);
    }

    @Override
    public Optional<UserAccount> findById(Long id) {
        return springDataRepo.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<UserAccount> findByUsername(String username) {
        return springDataRepo.findByUsername(username.toLowerCase()).map(this::toDomain);
    }

    @Override
    public Optional<UserAccount> findByEmail(String email) {
        return springDataRepo.findByEmail(email.toLowerCase()).map(this::toDomain);
    }

    @Override
    public Optional<UserAccount> findByUsernameOrEmail(String identifier) {
        String lower = identifier.toLowerCase();
        return springDataRepo.findByUsernameOrEmail(lower, lower).map(this::toDomain);
    }

    @Override
    public boolean existsByUsername(String username) {
        return springDataRepo.existsByUsername(username.toLowerCase());
    }

    @Override
    public boolean existsByEmail(String email) {
        return springDataRepo.existsByEmail(email.toLowerCase());
    }

    @Override
    public void deleteById(Long id) {
        springDataRepo.deleteById(id);
    }

    private UserJpaEntity toEntity(UserAccount domain) {
        UserJpaEntity entity = new UserJpaEntity(
                domain.getId(),
                domain.getUsername(),
                domain.getEmail(),
                domain.getPasswordHash(),
                domain.getName(),
                domain.getAvatarUrl(),
                domain.getBio(),
                domain.getLocation(),
                domain.getRole().name(),
                domain.getMemberSince(),
                domain.getCreatedAt(),
                domain.getUpdatedAt()
        );
        entity.setSessionVersion(domain.getSessionVersion());
        return entity;
    }

    private UserAccount toDomain(UserJpaEntity entity) {
        return new UserAccount(
                entity.getId(),
                entity.getUsername(),
                entity.getEmail(),
                entity.getPasswordHash(),
                entity.getName(),
                entity.getAvatarUrl(),
                entity.getBio(),
                entity.getLocation(),
                UserRole.fromString(entity.getRole()),
                entity.getMemberSince(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getSessionVersion()
        );
    }
}
