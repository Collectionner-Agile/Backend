package pe.collectioneer.notification.infrastructure.email;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import pe.collectioneer.notification.domain.model.EmailMessage;
import pe.collectioneer.notification.domain.repository.EmailSenderPort;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;

/**
 * Chooses how e-mail leaves the server (mail.provider):
 * <ul>
 *   <li>{@code none} (default): nothing is sent, as before this module existed;</li>
 *   <li>{@code log}: the message is written to the log, for local development only (reset codes
 *       would end up in production logs, so other profiles refuse to start with it);</li>
 *   <li>{@code smtp}: any SMTP service (mail.smtp.*: SMTP_HOST...), STARTTLS required.</li>
 * </ul>
 */
@Configuration
public class EmailSenders {

    private static final Logger log = LoggerFactory.getLogger(EmailSenders.class);

    @Bean
    public EmailSenderPort emailSender(
            @Value("${mail.provider:none}") String provider,
            @Value("${mail.from:Collectioneer <no-reply@collectioneer.pe>}") String from,
            @Value("${mail.smtp.host:}") String host,
            @Value("${mail.smtp.port:587}") int port,
            @Value("${mail.smtp.username:}") String username,
            @Value("${mail.smtp.password:}") String password,
            Environment environment) {
        return switch (provider.trim().toLowerCase(Locale.ROOT)) {
            case "", "none" -> new Disabled();
            case "log" -> {
                if (!environment.acceptsProfiles(Profiles.of("local", "dev", "test"))) {
                    throw new IllegalStateException("mail.provider=log is only allowed with the local, dev or test profile");
                }
                yield new Logging();
            }
            case "smtp" -> {
                if (host.isBlank()) {
                    throw new IllegalStateException("mail.provider=smtp needs SMTP_HOST");
                }
                yield new Smtp(smtp(host, port, username, password), from);
            }
            default -> throw new IllegalStateException("mail.provider must be none, log or smtp");
        };
    }

    static JavaMailSender smtp(String host, int port, String username, String password) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(host);
        sender.setPort(port);
        sender.setDefaultEncoding(StandardCharsets.UTF_8.name());
        Properties properties = sender.getJavaMailProperties();
        if (!username.isBlank()) {
            sender.setUsername(username);
            sender.setPassword(password);
            properties.put("mail.smtp.auth", "true");
        }
        properties.put("mail.smtp.starttls.enable", "true");
        properties.put("mail.smtp.starttls.required", "true");
        properties.put("mail.smtp.connectiontimeout", "10000");
        properties.put("mail.smtp.timeout", "10000");
        properties.put("mail.smtp.writetimeout", "10000");
        return sender;
    }

    static final class Disabled implements EmailSenderPort {
        @Override public boolean enabled() { return false; }
        @Override public void send(EmailMessage message) {
            log.debug("E-mail not sent (mail.provider=none): {}", message);
        }
    }

    static final class Logging implements EmailSenderPort {
        @Override public boolean enabled() { return true; }
        @Override public void send(EmailMessage message) {
            log.info("[LOCAL E-MAIL] to={} subject={}\n{}", message.to(), message.subject(), message.body());
        }
    }

    static final class Smtp implements EmailSenderPort {
        private final JavaMailSender sender;
        private final String from;

        Smtp(JavaMailSender sender, String from) {
            this.sender = sender;
            this.from = from;
        }

        @Override public boolean enabled() { return true; }

        @Override
        public void send(EmailMessage message) {
            try {
                MimeMessage mime = sender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(mime, false, StandardCharsets.UTF_8.name());
                InternetAddress[] parsed = InternetAddress.parse(from);
                helper.setFrom(new InternetAddress(parsed[0].getAddress(), parsed[0].getPersonal(), StandardCharsets.UTF_8.name()));
                helper.setTo(message.to());
                helper.setSubject(message.subject());
                helper.setText(message.body(), false);
                sender.send(mime);
            } catch (MessagingException | UnsupportedEncodingException | MailException ex) {
                throw new IllegalStateException("SMTP delivery failed: " + ex.getClass().getSimpleName(), ex);
            }
        }
    }
}
