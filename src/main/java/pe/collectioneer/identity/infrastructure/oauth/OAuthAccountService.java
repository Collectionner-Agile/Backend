package pe.collectioneer.identity.infrastructure.oauth;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.identity.infrastructure.persistence.ExternalIdentityJpaEntity;
import pe.collectioneer.identity.infrastructure.persistence.SpringDataExternalIdentityRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.security.SecureRandom;
import java.util.Set;

@Service
public class OAuthAccountService {
    private static final Set<String> PROVIDERS = Set.of("google", "github");
    private static final SecureRandom RANDOM = new SecureRandom();
    private final UserRepositoryPort users;
    private final SpringDataExternalIdentityRepository identities;

    public OAuthAccountService(UserRepositoryPort users, SpringDataExternalIdentityRepository identities) {
        this.users = users;
        this.identities = identities;
    }

    @Transactional
    public UserAccount resolveOrCreate(String provider, String subject, String email,
                                       boolean verifiedEmail, String displayName, String avatarUrl) {
        if (!PROVIDERS.contains(provider) || subject == null || subject.isBlank() || subject.length() > 255) {
            throw new BadCredentialsException("Identidad externa inválida");
        }
        var identity = identities.findByProviderAndProviderSubject(provider, subject);
        if (identity.isPresent()) {
            return users.findById(identity.get().getUserId())
                    .orElseThrow(() -> new BadCredentialsException("Cuenta externa inválida"));
        }
        if (!verifiedEmail || email == null || email.isBlank()) {
            throw new BadCredentialsException("Se requiere correo verificado");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        // Email never links identities implicitly. Existing local accounts must use a separate
        // authenticated linking flow; rejecting here prevents provider-email takeover.
        if (users.existsByEmail(normalizedEmail)) {
            throw new BadCredentialsException("Cuenta existente; inicia sesión con el método original");
        }
        String username = generateUsername(provider, subject);
        for (int attempt = 0; attempt < 5 && users.existsByUsername(username); attempt++) {
            byte[] suffix = new byte[12];
            RANDOM.nextBytes(suffix);
            username = "u_" + HexFormat.of().formatHex(suffix);
        }
        if (users.existsByUsername(username)) {
            throw new BadCredentialsException("No se pudo asignar usuario único");
        }
        String name = displayName == null || displayName.isBlank()
                ? username : displayName.trim();
        if (name.length() < 2) name = username;
        if (name.length() > 150) name = name.substring(0, 150);
        UserAccount account = users.save(UserAccount.createOAuth(username, normalizedEmail, name, avatarUrl));
        identities.saveAndFlush(new ExternalIdentityJpaEntity(account.getId(), provider, subject));
        return account;
    }

    private static String generateUsername(String provider, String subject) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((provider + ":" + subject).getBytes(StandardCharsets.UTF_8));
            return "u_" + HexFormat.of().formatHex(hash, 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
