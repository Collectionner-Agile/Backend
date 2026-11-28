package pe.collectioneer.identity.infrastructure.oauth;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.application.dto.LoginResponse;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.identity.infrastructure.persistence.OAuthLoginTicketJpaEntity;
import pe.collectioneer.identity.infrastructure.persistence.SpringDataOAuthLoginTicketRepository;
import pe.collectioneer.shared.infrastructure.security.JwtTokenProvider;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

@Service
public class OAuthTicketService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SpringDataOAuthLoginTicketRepository tickets;
    private final UserRepositoryPort users;
    private final JwtTokenProvider jwt;

    public OAuthTicketService(SpringDataOAuthLoginTicketRepository tickets,
                              UserRepositoryPort users, JwtTokenProvider jwt) {
        this.tickets = tickets;
        this.users = users;
        this.jwt = jwt;
    }

    @Transactional
    public String issue(Long userId) {
        tickets.deleteExpired(Instant.now());
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tickets.saveAndFlush(new OAuthLoginTicketJpaEntity(hash(raw), userId, Instant.now().plusSeconds(60)));
        return raw;
    }

    @Transactional
    public LoginResponse exchange(String rawTicket) {
        if (rawTicket == null || !rawTicket.matches("[A-Za-z0-9_-]{43}")) {
            throw new BadCredentialsException("Ticket OAuth inválido");
        }
        OAuthLoginTicketJpaEntity ticket = tickets.findForExchange(hash(rawTicket))
                .orElseThrow(() -> new BadCredentialsException("Ticket OAuth inválido"));
        if (ticket.getUsedAt() != null || !ticket.getExpiresAt().isAfter(Instant.now())) {
            throw new BadCredentialsException("Ticket OAuth expirado o usado");
        }
        ticket.markUsed();
        tickets.saveAndFlush(ticket);
        var user = users.findById(ticket.getUserId())
                .orElseThrow(() -> new BadCredentialsException("Cuenta OAuth inválida"));
        return new LoginResponse(jwt.generateToken(
                        user.getId(), user.getUsername(), user.getRole().name(), user.getSessionVersion()),
                user.getId(), user.getUsername(), user.getEmail(), user.getName());
    }

    private static String hash(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
