package pe.collectioneer.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import pe.collectioneer.auction.application.usecase.CloseExpiredAuctionsUseCase;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;
import pe.collectioneer.notification.domain.model.EmailMessage;
import pe.collectioneer.notification.domain.repository.EmailSenderPort;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What follows a committed bid or settlement must never need a second connection while the first
 * is still held: with a small pool (Supabase uses 5), a few simultaneous bids would otherwise all
 * wait for each other until the connection timeout. A pool of one shows it with a single bid.
 * Skipped when Docker is not available.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"auctions.settlement.enabled=false", "mail.provider=smtp", "mail.smtp.host=smtp.invalid"})
@AutoConfigureMockMvc
@DirtiesContext
class NotificationConnectionPoolPostgresTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void singleConnectionPool(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "1");
        registry.add("spring.datasource.hikari.connection-timeout", () -> "2000");
    }

    static class Outbox implements EmailSenderPort {
        final List<EmailMessage> sent = new CopyOnWriteArrayList<>();

        @Override public boolean enabled() { return true; }
        @Override public void send(EmailMessage message) { sent.add(message); }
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
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CloseExpiredAuctionsUseCase closer;
    @Autowired private Outbox outbox;

    @Test
    @DisplayName("With a single pooled connection, a bid and the settlement still write their notifications")
    void notificationsNeedOnlyOneConnection() throws Exception {
        String seller = register("poolseller");
        String bob = register("poolbob");
        String carol = register("poolcarol");
        long piece = id(seller, "/api/v1/collectibles",
                "{\"name\":\"Omega Seamaster\",\"description\":\"x\",\"communityId\":1,\"value\":100,\"category\":\"Relojes\"}");
        long auction = id(seller, "/api/v1/auctions",
                "{\"collectibleId\":" + piece + ",\"startingPrice\":100,\"durationHours\":1}");

        bid(bob, auction, 150);
        bid(carol, auction, 200);

        awaitNotifications("poolseller", "NEW_BID", "NEW_BID");
        awaitNotifications("poolbob", "OUTBID");

        jdbc.update("UPDATE auctions SET deadline = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(5)), auction);
        assertThat(closer.run().settled()).isEqualTo(1);

        awaitNotifications("poolcarol", "AUCTION_WON");
        awaitNotifications("poolbob", "OUTBID", "AUCTION_LOST");
        awaitNotifications("poolseller", "NEW_BID", "NEW_BID", "AUCTION_SOLD");

        // The result e-mails are built from the database in an after-commit listener too.
        await(() -> outbox.sent.size() >= 2);
        assertThat(outbox.sent).extracting(EmailMessage::to)
                .containsExactlyInAnyOrder("poolcarol@collectioneer.pe", "poolseller@collectioneer.pe");
    }

    @Test
    @DisplayName("With a single pooled connection, a purchase still notifies the seller")
    void saleNotificationsNeedOnlyOneConnection() throws Exception {
        String seller = register("salepoolseller");
        String buyer = register("salepoolbuyer");
        long piece = id(seller, "/api/v1/collectibles",
                "{\"name\":\"Casio F91W\",\"description\":\"x\",\"communityId\":1,\"value\":100,\"category\":\"Relojes\"}");
        long sale = id(seller, "/api/v1/sales", "{\"collectibleId\":" + piece + ",\"price\":350}");

        mockMvc.perform(post("/api/v1/sales/" + sale + "/purchase").header(HttpHeaders.AUTHORIZATION, "Bearer " + buyer))
                .andExpect(status().isOk());

        awaitNotifications("salepoolseller", "SALE_PURCHASED");
    }

    private String register(String username) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(username, username + "@collectioneer.pe", "Password123!", username);
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private long id(String bearer, String url, String body) throws Exception {
        return objectMapper.readTree(mockMvc.perform(post(url)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private void bid(String bearer, long auction, int amount) throws Exception {
        id(bearer, "/api/v1/auctions/bids", "{\"auctionId\":" + auction + ",\"amount\":" + amount + "}");
    }

    /** A user's notification types, oldest first; waits for them to be written. */
    private void awaitNotifications(String username, String... expected) throws InterruptedException {
        List<String>[] found = new List[1];
        await(() -> {
            found[0] = jdbc.queryForList("SELECT n.type FROM notifications n JOIN users u ON u.id = n.user_id "
                    + "WHERE u.username = ? ORDER BY n.id", String.class, username);
            return found[0].size() >= expected.length;
        });
        assertThat(found[0]).as("notifications of %s", username).containsExactly(expected);
    }

    private static void await(java.util.function.BooleanSupplier done) throws InterruptedException {
        Instant limit = Instant.now().plus(Duration.ofSeconds(10));
        while (!done.getAsBoolean() && Instant.now().isBefore(limit)) {
            Thread.sleep(50);
        }
    }
}
