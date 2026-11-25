package pe.collectioneer.notification.application.usecase;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.notification.domain.model.EmailMessage;
import pe.collectioneer.notification.domain.repository.EmailSenderPort;
import pe.collectioneer.shared.domain.AuctionClosed;
import pe.collectioneer.shared.domain.PasswordResetRequested;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * E-mails triggered by committed events: the password reset code and auction results.
 *
 * <p>Sent on a background (virtual) thread after commit: a slow SMTP server never delays the
 * request, and "forgot password" answers in the same time whether or not the address exists.
 * Delivery failures are logged without the message body.
 */
@Service
public class TransactionalEmails {

    private static final Logger log = LoggerFactory.getLogger(TransactionalEmails.class);

    private final EmailSenderPort sender;
    private final UserRepositoryPort users;
    private final CollectibleRepositoryPort collectibles;
    private final String resetUrl;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public TransactionalEmails(
            EmailSenderPort sender,
            UserRepositoryPort users,
            CollectibleRepositoryPort collectibles,
            @Value("${mail.reset-url:http://localhost:3000/reset-password}") String resetUrl) {
        this.sender = sender;
        this.users = users;
        this.collectibles = collectibles;
        this.resetUrl = resetUrl;
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onPasswordReset(PasswordResetRequested event) {
        if (!sender.enabled()) return;
        dispatch(List.of(passwordReset(event)));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAuctionClosed(AuctionClosed event) {
        if (!sender.enabled()) return;
        dispatch(auctionResult(event));
    }

    EmailMessage passwordReset(PasswordResetRequested event) {
        long minutes = Math.max(1, Duration.between(Instant.now(), event.expiresAt()).toMinutes());
        String link = resetUrl + (resetUrl.contains("?") ? "&" : "?") + "token="
                + URLEncoder.encode(event.token(), StandardCharsets.UTF_8);
        String body = """
                Hola %s:

                Recibimos una solicitud para restablecer la contraseña de tu cuenta de Collectioneer.

                En la app, abre "Restablecer contraseña" e ingresa:
                  Usuario: %s
                  Código: %s

                O abre este enlace: %s

                El código vence en %d minutos y solo funciona una vez. Si no lo pediste, ignora este
                correo: tu contraseña sigue siendo la misma.
                """.formatted(event.name(), event.username(), event.token(), link, minutes);
        return new EmailMessage(event.email(), "Restablece tu contraseña de Collectioneer", body);
    }

    List<EmailMessage> auctionResult(AuctionClosed event) {
        String piece = collectibles.findById(event.collectibleId()).map(c -> c.getName()).orElse("tu pieza");
        UserAccount seller = users.findById(event.auctioneerId()).orElse(null);
        UserAccount winner = event.winnerId() == null ? null : users.findById(event.winnerId()).orElse(null);
        List<EmailMessage> messages = new ArrayList<>();
        if (event.sold() && winner != null) {
            messages.add(new EmailMessage(winner.getEmail(), "Ganaste la subasta de «" + piece + "»", """
                    Hola %s:

                    La subasta de «%s» terminó y tu oferta de %s fue la más alta.

                    Encuentra los detalles en la app, en Mis pujas → Ganadas, y coordina la entrega con @%s.
                    """.formatted(winner.getName(), piece, soles(event.winningBid()),
                    seller == null ? "el vendedor" : seller.getUsername())));
        }
        if (seller != null) {
            String body = event.sold()
                    ? """
                    Hola %s:

                    Tu subasta de «%s» terminó. Ganó @%s con %s.

                    Encuentra los detalles en la app, en Mis subastas.
                    """.formatted(seller.getName(), piece, winner == null ? "un coleccionista" : winner.getUsername(),
                    soles(event.winningBid()))
                    : """
                    Hola %s:

                    Tu subasta de «%s» terminó sin ofertas. La pieza vuelve a estar disponible: puedes
                    publicarla otra vez cuando quieras.
                    """.formatted(seller.getName(), piece);
            messages.add(new EmailMessage(seller.getEmail(), "Terminó tu subasta de «" + piece + "»", body));
        }
        return messages;
    }

    static String soles(BigDecimal amount) {
        return amount == null ? "S/ —" : "S/ " + String.format(java.util.Locale.US, "%,.2f", amount.setScale(2, RoundingMode.HALF_UP));
    }

    private void dispatch(List<EmailMessage> messages) {
        for (EmailMessage message : messages) {
            executor.execute(() -> {
                try {
                    sender.send(message);
                } catch (RuntimeException ex) {
                    log.warn("E-mail not delivered ({}): {}", message, ex.getMessage());
                }
            });
        }
    }
}
