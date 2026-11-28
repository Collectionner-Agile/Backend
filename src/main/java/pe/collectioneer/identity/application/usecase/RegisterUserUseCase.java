package pe.collectioneer.identity.application.usecase;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;
import pe.collectioneer.identity.application.dto.RegisterUserResponse;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.ResourceConflictException;
import pe.collectioneer.shared.infrastructure.security.JwtTokenProvider;

@Service
public class RegisterUserUseCase {

    private final UserRepositoryPort userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;

    public RegisterUserUseCase(
            UserRepositoryPort userRepository,
            PasswordEncoder passwordEncoder,
            JwtTokenProvider tokenProvider) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenProvider = tokenProvider;
    }

    @Transactional
    public RegisterUserResponse execute(RegisterUserRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new ResourceConflictException("El nombre de usuario '" + request.username() + "' ya está registrado.");
        }
        if (userRepository.existsByEmail(request.email())) {
            throw new ResourceConflictException("El correo electrónico '" + request.email() + "' ya está registrado.");
        }

        String passwordHash = passwordEncoder.encode(request.password());
        UserAccount newAccount = UserAccount.createNew(
                request.username(),
                request.email(),
                passwordHash,
                request.name()
        );

        UserAccount savedAccount = userRepository.save(newAccount);

        String token = tokenProvider.generateToken(
                savedAccount.getId(),
                savedAccount.getUsername(),
                savedAccount.getRole().name(),
                savedAccount.getSessionVersion()
        );

        return new RegisterUserResponse(
                token,
                new RegisterUserResponse.UserDto(
                        savedAccount.getId(),
                        savedAccount.getUsername(),
                        savedAccount.getEmail(),
                        savedAccount.getName()
                )
        );
    }
}
