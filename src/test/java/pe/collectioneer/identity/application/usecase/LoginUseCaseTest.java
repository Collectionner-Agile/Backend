package pe.collectioneer.identity.application.usecase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import pe.collectioneer.identity.application.dto.LoginRequest;
import pe.collectioneer.identity.application.dto.LoginResponse;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.AuthenticationFailedException;
import pe.collectioneer.shared.infrastructure.security.JwtTokenProvider;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginUseCaseTest {

    @Mock
    private UserRepositoryPort userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider tokenProvider;

    private LoginUseCase loginUseCase;

    @BeforeEach
    void setUp() {
        loginUseCase = new LoginUseCase(userRepository, passwordEncoder, tokenProvider);
    }

    @Test
    @DisplayName("Successful login returns JWT token and user info")
    void shouldLoginSuccessfully() {
        UserAccount user = UserAccount.createNew("johndoe", "john@example.com", "$2a$12$hashedPassword", "John Doe");
        user.setId(1L);

        when(userRepository.findByUsernameOrEmail("johndoe")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret123", "$2a$12$hashedPassword")).thenReturn(true);
        when(tokenProvider.generateToken(anyLong(), anyString(), anyString(), anyInt())).thenReturn("mocked.jwt.token");

        LoginResponse response = loginUseCase.execute(new LoginRequest("johndoe", "secret123"));

        assertThat(response.token()).isEqualTo("mocked.jwt.token");
        assertThat(response.userId()).isEqualTo(1L);
        assertThat(response.username()).isEqualTo("johndoe");
        assertThat(response.email()).isEqualTo("john@example.com");
    }

    @Test
    @DisplayName("Login with non-existent user throws AuthenticationFailedException")
    void shouldFailWhenUserNotFound() {
        when(userRepository.findByUsernameOrEmail("nonexistent")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> loginUseCase.execute(new LoginRequest("nonexistent", "secret123")))
                .isInstanceOf(AuthenticationFailedException.class);
    }

    @Test
    @DisplayName("Login with incorrect password throws AuthenticationFailedException")
    void shouldFailWhenPasswordDoesNotMatch() {
        UserAccount user = UserAccount.createNew("johndoe", "john@example.com", "$2a$12$hashedPassword", "John Doe");
        user.setId(1L);

        when(userRepository.findByUsernameOrEmail("johndoe")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrongPassword", "$2a$12$hashedPassword")).thenReturn(false);

        assertThatThrownBy(() -> loginUseCase.execute(new LoginRequest("johndoe", "wrongPassword")))
                .isInstanceOf(AuthenticationFailedException.class);
    }
}
