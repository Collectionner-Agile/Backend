package pe.collectioneer.notification.infrastructure.email;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailSendersTest {

    private final EmailSenders config = new EmailSenders();

    private static MockEnvironment profile(String name) {
        MockEnvironment environment = new MockEnvironment();
        if (name != null) environment.setActiveProfiles(name);
        return environment;
    }

    @Test
    @DisplayName("none sends nothing; log only in local profiles; smtp needs a host and uses STARTTLS")
    void providers() {
        assertThat(config.emailSender("none", "a <a@b.pe>", "", 587, "", "", profile(null)).enabled()).isFalse();
        assertThat(config.emailSender("log", "a <a@b.pe>", "", 587, "", "", profile("local")).enabled()).isTrue();
        assertThatThrownBy(() -> config.emailSender("log", "a <a@b.pe>", "", 587, "", "", profile("supabase")))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> config.emailSender("smtp", "a <a@b.pe>", "", 587, "", "", profile(null)))
                .hasMessageContaining("SMTP_HOST");
        assertThat(config.emailSender("smtp", "a <a@b.pe>", "smtp.test", 587, "u", "p", profile(null)).enabled()).isTrue();
        assertThatThrownBy(() -> config.emailSender("sendmail", "a <a@b.pe>", "", 587, "", "", profile(null)))
                .isInstanceOf(IllegalStateException.class);

        JavaMailSenderImpl smtp = (JavaMailSenderImpl) EmailSenders.smtp("smtp.test", 2525, "user", "secret");
        assertThat(smtp.getJavaMailProperties()).containsEntry("mail.smtp.starttls.required", "true")
                .containsEntry("mail.smtp.auth", "true");
        assertThat(smtp.getPort()).isEqualTo(2525);
    }
}
