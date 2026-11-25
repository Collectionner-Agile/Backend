package pe.collectioneer.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import pe.collectioneer.auction.application.usecase.CloseExpiredAuctionsUseCase;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;
import pe.collectioneer.notification.domain.model.EmailMessage;
import pe.collectioneer.notification.domain.repository.EmailSenderPort;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Password reset codes and auction results arrive by e-mail, after commit, off the request thread. */
@SpringBootTest(properties = {"auctions.settlement.enabled=false", "mail.provider=smtp", "mail.smtp.host=smtp.invalid"})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class EmailIntegrationTest {

    static class Outbox implements EmailSenderPort {
        final List<EmailMessage> sent = new CopyOnWriteArrayList<>();

        @Override public boolean enabled() { return true; }
        @Override public void send(EmailMessage message) { sent.add(message); }

        List<EmailMessage> await(int count) throws InterruptedException {
            for (int i = 0; i < 100 && sent.size() < count; i++) Thread.sleep(50);
            return List.copyOf(sent);
        }
    }

    @TestConfiguration
    static class Mail {
        @Bean
        @Primary
        Outbox outbox() {
            return new Outbox();
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private Outbox outbox;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CloseExpiredAuctionsUseCase closer;

    private String register(String username) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(username, username + "@collectioneer.pe", "Password123!", "Nombre " + username);
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    @BeforeEach
    void clear() {
        outbox.sent.clear();
    }

    @Test
    @DisplayName("The e-mailed code resets the password; unknown addresses get the same answer and no e-mail")
    void passwordReset() throws Exception {
        register("ana");

        mockMvc.perform(post("/api/v1/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nadie@collectioneer.pe\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Si el correo está registrado, te enviaremos un código para restablecer tu contraseña."));
        mockMvc.perform(post("/api/v1/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ana@collectioneer.pe\"}"))
                .andExpect(status().isOk());

        EmailMessage mail = outbox.await(1).get(0);
        assertThat(outbox.sent).hasSize(1);
        assertThat(mail.to()).isEqualTo("ana@collectioneer.pe");
        assertThat(mail.body()).contains("Usuario: ana").contains("reset-password?token=");
        assertThat(mail.toString()).doesNotContain("Código");
        Matcher code = Pattern.compile("Código: ([0-9a-f]{64})").matcher(mail.body());
        assertThat(code.find()).isTrue();

        mockMvc.perform(post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ana\",\"newPassword\":\"Nueva12345!\",\"recoveryToken\":\"" + code.group(1) + "\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ana\",\"password\":\"Nueva12345!\"}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("When an auction ends, the winner and the seller are told the result")
    void auctionResult() throws Exception {
        String seller = register("vendedor");
        String buyer = register("comprador");
        long piece = objectMapper.readTree(mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Rolex Submariner\",\"description\":\"x\",\"communityId\":1,\"value\":100,\"category\":\"Relojes\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        long auction = objectMapper.readTree(mockMvc.perform(post("/api/v1/auctions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"collectibleId\":" + piece + ",\"startingPrice\":1000,\"durationHours\":1}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(post("/api/v1/auctions/bids")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"auctionId\":" + auction + ",\"amount\":1250.5}"))
                .andExpect(status().isCreated());
        jdbc.update("UPDATE auctions SET deadline = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(5)), auction);

        closer.run();

        List<EmailMessage> mails = outbox.await(2);
        assertThat(mails).extracting(EmailMessage::to)
                .containsExactlyInAnyOrder("comprador@collectioneer.pe", "vendedor@collectioneer.pe");
        EmailMessage toWinner = mails.stream().filter(m -> m.to().startsWith("comprador")).findFirst().orElseThrow();
        assertThat(toWinner.subject()).isEqualTo("Ganaste la subasta de «Rolex Submariner»");
        assertThat(toWinner.body()).contains("S/ 1,250.50").contains("@vendedor");
        EmailMessage toSeller = mails.stream().filter(m -> m.to().startsWith("vendedor")).findFirst().orElseThrow();
        assertThat(toSeller.body()).contains("Ganó @comprador con S/ 1,250.50");
    }
}
