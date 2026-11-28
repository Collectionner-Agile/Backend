package pe.collectioneer.shared.infrastructure.security;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;

import java.util.Objects;
import java.util.Optional;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepositoryPort userRepository;

    public CustomUserDetailsService(UserRepositoryPort userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        UserAccount account = userRepository.findByUsernameOrEmail(username)
                .orElseThrow(() -> new UsernameNotFoundException("Usuario no encontrado: " + username));

        return principal(account);
    }

    /**
     * The account a session token belongs to, if the session is still open. By ID, never by name: a
     * name is free again once its account is deleted, and IDs are not reused.
     */
    public Optional<UserDetails> findForSession(Long userId, Integer sessionVersion) {
        return userRepository.findById(userId)
                .filter(account -> Objects.equals(account.getSessionVersion(), sessionVersion))
                .map(this::principal);
    }

    private UserDetails principal(UserAccount account) {
        return new UserPrincipal(
                account.getId(),
                account.getUsername(),
                account.getEmail(),
                account.getPasswordHash(),
                account.getRole().name()
        );
    }
}
