package pe.collectioneer.identity.application.usecase;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.application.dto.LoginRequest;
import pe.collectioneer.identity.application.dto.LoginResponse;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.AuthenticationFailedException;
import pe.collectioneer.shared.infrastructure.security.JwtTokenProvider;

@Service
public class LoginUseCase {

    private final UserRepositoryPort userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;

    public LoginUseCase(
            UserRepositoryPort userRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenProvider tokenProvider) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenProvider = tokenProvider;
    }

    @Transactional(readOnly = true)
    public LoginResponse execute(LoginRequest request) {
        UserAccount account = userRepository.findByUsernameOrEmail(request.username())
                .orElseThrow(AuthenticationFailedException::new);

        if (account.getPasswordHash() == null ||
                !passwordEncoder.matches(request.password(), account.getPasswordHash())) {
            throw new AuthenticationFailedException();
        }

        String token = tokenProvider.generateToken(
                account.getId(), account.getUsername(), account.getRole().name(), account.getSessionVersion());

        return new LoginResponse(
                token,
                account.getId(),
                account.getUsername(),
                account.getEmail(),
                account.getName()
        );
    }
}
