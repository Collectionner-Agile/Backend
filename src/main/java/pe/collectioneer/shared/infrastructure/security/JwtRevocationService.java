package pe.collectioneer.shared.infrastructure.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JwtRevocationService {
    private final SpringDataRevokedTokenRepository repository;
    private final JwtTokenProvider tokenProvider;

    public JwtRevocationService(SpringDataRevokedTokenRepository repository, JwtTokenProvider tokenProvider) {
        this.repository = repository;
        this.tokenProvider = tokenProvider;
    }

    @Transactional
    public void revoke(String token) {
        if (token == null || token.isBlank() || !tokenProvider.validateToken(token)) return;
        repository.save(new RevokedTokenJpaEntity(hash(token), tokenProvider.getExpirationFromToken(token).toInstant()));
    }

    @Transactional(readOnly = true)
    public boolean isRevoked(String token) {
        return repository.existsByTokenHashAndExpiresAtAfter(hash(token), Instant.now());
    }

    // Avoid forcing lazy JPA repository boot during Vercel's container readiness window.
    // Expired JWTs already fail validation; this only delays storage cleanup by one minute.
    @Scheduled(initialDelay = 60000L, fixedDelay = 3600000L)
    @Transactional
    public void purgeExpired() {
        repository.deleteExpired(Instant.now());
    }

    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
