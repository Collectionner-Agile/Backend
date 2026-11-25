package pe.collectioneer.identity.application.usecase;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.application.dto.ForgotPasswordRequest;
import pe.collectioneer.identity.domain.model.PasswordResetToken;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.PasswordResetTokenRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.PasswordResetRequested;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Optional;

@Service
public class ForgotPasswordUseCase {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    @Value("${auth.password-reset.expose-token-in-local:false}")
    private boolean exposeResetTokenInLocal;

    private final Environment environment;

    private final UserRepositoryPort userRepository;
    private final PasswordResetTokenRepositoryPort tokenRepository;
    private final ApplicationEventPublisher events;

    public ForgotPasswordUseCase(
            UserRepositoryPort userRepository,
            PasswordResetTokenRepositoryPort tokenRepository,
            Environment environment,
            ApplicationEventPublisher events) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.environment = environment;
        this.events = events;
    }

    @Transactional
    public void execute(ForgotPasswordRequest request) {
        Optional<UserAccount> userOpt = userRepository.findByEmail(request.email().trim().toLowerCase());

        if (userOpt.isEmpty()) {
            // Avoid account enumeration and avoid putting submitted personal data in logs.
            return;
        }

        UserAccount user = userOpt.get();

        // Invalidate prior active tokens
        tokenRepository.invalidateAllTokensForUser(user.getId());

        // Generate 32 bytes high-entropy random token
        byte[] randomBytes = new byte[32];
        SECURE_RANDOM.nextBytes(randomBytes);
        String rawToken = HexFormat.of().formatHex(randomBytes);

        String tokenHash = hashToken(rawToken);
        Instant expiresAt = Instant.now().plus(15, ChronoUnit.MINUTES);

        PasswordResetToken resetToken = PasswordResetToken.create(user.getId(), tokenHash, expiresAt);
        tokenRepository.save(resetToken);

        // E-mailed after commit, in the background (notification module, mail.provider).
        events.publishEvent(new PasswordResetRequested(
                user.getId(), user.getEmail(), user.getUsername(), user.getName(), rawToken, expiresAt));

        boolean developmentProfile = environment.acceptsProfiles(org.springframework.core.env.Profiles.of("local", "dev", "test"));
        if (developmentProfile && exposeResetTokenInLocal) {
            // Local-only development delivery channel. Never enable in staging or production.
            System.err.println("[LOCAL PASSWORD RESET] Recovery token: " + rawToken);
        }
    }

    public static String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algoritmo SHA-256 no disponible en la JVM", e);
        }
    }
}
