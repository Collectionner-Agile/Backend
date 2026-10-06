package pe.collectioneer.identity.application.usecase;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.application.dto.ResetPasswordRequest;
import pe.collectioneer.identity.domain.model.PasswordResetToken;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.PasswordResetTokenRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.EntityNotFoundException;

import java.time.Instant;

@Service
public class ResetPasswordUseCase {

    private final UserRepositoryPort userRepository;
    private final PasswordResetTokenRepositoryPort tokenRepository;
    private final PasswordEncoder passwordEncoder;

    public ResetPasswordUseCase(
            UserRepositoryPort userRepository,
            PasswordResetTokenRepositoryPort tokenRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public void execute(ResetPasswordRequest request) {
        UserAccount user = userRepository.findByUsernameOrEmail(request.username())
                .orElseThrow(() -> new EntityNotFoundException("Usuario no encontrado: " + request.username()));

        String tokenHash = ForgotPasswordUseCase.hashToken(request.recoveryToken().trim());

        PasswordResetToken resetToken = tokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new BusinessRuleValidationException("Token de recuperación no válido o inexistente.", "INVALID_TOKEN"));

        if (!resetToken.getUserId().equals(user.getId())) {
            throw new BusinessRuleValidationException("El token de recuperación no corresponde a este usuario.", "INVALID_TOKEN");
        }

        if (resetToken.isUsed()) {
            throw new BusinessRuleValidationException("El token de recuperación ya ha sido utilizado.", "TOKEN_ALREADY_USED");
        }

        if (Instant.now().isAfter(resetToken.getExpiresAt())) {
            throw new BusinessRuleValidationException("El token de recuperación ha expirado.", "TOKEN_EXPIRED");
        }

        resetToken.markAsUsed();
        tokenRepository.save(resetToken);

        String newPasswordHash = passwordEncoder.encode(request.newPassword());
        user.updatePassword(newPasswordHash);
        userRepository.save(user);
    }
}
