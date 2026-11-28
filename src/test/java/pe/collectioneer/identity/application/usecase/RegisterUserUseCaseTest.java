package pe.collectioneer.identity.application.usecase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;
import pe.collectioneer.identity.application.dto.RegisterUserResponse;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.ResourceConflictException;
import pe.collectioneer.shared.infrastructure.security.JwtTokenProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegisterUserUseCaseTest {

    @Mock
    private UserRepositoryPort userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider tokenProvider;

    private RegisterUserUseCase registerUserUseCase;

    @BeforeEach
    void setUp() {
        registerUserUseCase = new RegisterUserUseCase(userRepository, passwordEncoder, tokenProvider);
    }

    @Test
    @DisplayName("Successful registration saves user, hashes password, and returns token")
    void shouldRegisterUserSuccessfully() {
        RegisterUserRequest request = new RegisterUserRequest("newuser", "new@example.com", "Secret123!", "New User");

        when(userRepository.existsByUsername("newuser")).thenReturn(false);
        when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Secret123!")).thenReturn("$2a$12$encodedHash");
        when(userRepository.save(any(UserAccount.class))).thenAnswer(invocation -> {
            UserAccount account = invocation.getArgument(0);
            account.setId(42L);
            return account;
        });
        when(tokenProvider.generateToken(anyLong(), anyString(), anyString(), anyInt())).thenReturn("mocked.jwt.token");

        RegisterUserResponse response = registerUserUseCase.execute(request);

        assertThat(response.token()).isEqualTo("mocked.jwt.token");
        assertThat(response.user().id()).isEqualTo(42L);
        assertThat(response.user().username()).isEqualTo("newuser");
        assertThat(response.user().email()).isEqualTo("new@example.com");
    }

    @Test
    @DisplayName("Registration rejects duplicate username with ResourceConflictException")
    void shouldRejectDuplicateUsername() {
        RegisterUserRequest request = new RegisterUserRequest("existinguser", "unique@example.com", "Secret123!", "Name");
        when(userRepository.existsByUsername("existinguser")).thenReturn(true);

        assertThatThrownBy(() -> registerUserUseCase.execute(request))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining("nombre de usuario 'existinguser' ya está registrado");
    }

    @Test
    @DisplayName("Registration rejects duplicate email with ResourceConflictException")
    void shouldRejectDuplicateEmail() {
        RegisterUserRequest request = new RegisterUserRequest("newuser", "existing@example.com", "Secret123!", "Name");
        when(userRepository.existsByUsername("newuser")).thenReturn(false);
        when(userRepository.existsByEmail("existing@example.com")).thenReturn(true);

        assertThatThrownBy(() -> registerUserUseCase.execute(request))
                .isInstanceOf(ResourceConflictException.class)
                .hasMessageContaining("correo electrónico 'existing@example.com' ya está registrado");
    }
}
