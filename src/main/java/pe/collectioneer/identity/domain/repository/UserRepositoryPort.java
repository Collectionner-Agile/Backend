package pe.collectioneer.identity.domain.repository;

import pe.collectioneer.identity.domain.model.UserAccount;

import java.util.Optional;

public interface UserRepositoryPort {
    UserAccount save(UserAccount userAccount);
    Optional<UserAccount> findById(Long id);
    Optional<UserAccount> findByUsername(String username);
    Optional<UserAccount> findByEmail(String email);
    Optional<UserAccount> findByUsernameOrEmail(String identifier);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
    void deleteById(Long id);
}
