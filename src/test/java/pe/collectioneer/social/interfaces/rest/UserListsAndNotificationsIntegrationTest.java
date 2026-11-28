package pe.collectioneer.social.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import pe.collectioneer.auction.application.usecase.CloseExpiredAuctionsUseCase;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;
import pe.collectioneer.notification.application.usecase.NotificationProducer;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Favorites, watchlist and notifications live on the server and follow what happens in auctions. */
@SpringBootTest(properties = "auctions.settlement.enabled=false")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class UserListsAndNotificationsIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CloseExpiredAuctionsUseCase closer;
    @Autowired private NotificationProducer producer;

    /** Notifications are written in the background, after the request answers. */
    private void awaitNotifications() throws InterruptedException {
        assertThat(producer.awaitPending(Duration.ofSeconds(10))).isTrue();
    }

    private String register(String username) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(username, username + "@collectioneer.pe", "Password123!", username);
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private JsonNode json(String bearer, String url) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private long piece(String bearer, String name) throws Exception {
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"description\":\"x\",\"communityId\":1,\"value\":100,\"category\":\"Relojes\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private void bid(String bearer, long auction, int amount) throws Exception {
        mockMvc.perform(post("/api/v1/auctions/bids")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"auctionId\":" + auction + ",\"amount\":" + amount + "}"))
                .andExpect(status().isCreated());
    }

    private List<String> types(String bearer) throws Exception {
        List<String> types = new ArrayList<>();
        json(bearer, "/api/v1/users/me/notifications").get("items").forEach(n -> types.add(n.get("type").asText()));
        return types;
    }

    @Test
    @DisplayName("Favorites: add, list, remove, idempotent, unknown pieces refused, local list merged by sync")
    void favorites() throws Exception {
        String ana = register("ana");
        long a = piece(ana, "Casio F91W");
        long b = piece(ana, "Seiko 5");

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(put("/api/v1/users/me/favorites/" + a).header(HttpHeaders.AUTHORIZATION, "Bearer " + ana))
                    .andExpect(status().isNoContent());
        }
        assertThat(json(ana, "/api/v1/users/me/favorites").get("ids")).hasSize(1);
        mockMvc.perform(put("/api/v1/users/me/favorites/999999").header(HttpHeaders.AUTHORIZATION, "Bearer " + ana))
                .andExpect(status().isNotFound());

        JsonNode synced = objectMapper.readTree(mockMvc.perform(post("/api/v1/users/me/favorites/sync")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ana)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\":[" + b + ", 999999, " + a + "]}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(synced.get("ids")).extracting(JsonNode::asLong).containsExactlyInAnyOrder(a, b);

        mockMvc.perform(delete("/api/v1/users/me/favorites/" + a).header(HttpHeaders.AUTHORIZATION, "Bearer " + ana))
                .andExpect(status().isNoContent());
        assertThat(json(ana, "/api/v1/users/me/favorites").get("ids")).extracting(JsonNode::asLong).containsExactly(b);
        mockMvc.perform(get("/api/v1/users/me/favorites")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Bids and results notify the outbid, the seller, watchers, the winner and the losers")
    void notifications() throws Exception {
        String seller = register("seller");
        String watcher = register("watcher");
        String bob = register("bob");
        String carol = register("carol");
        long auction = objectMapper.readTree(mockMvc.perform(post("/api/v1/auctions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"collectibleId\":" + piece(seller, "Omega Seamaster") + ",\"startingPrice\":100,\"durationHours\":1}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        mockMvc.perform(put("/api/v1/users/me/watchlist/" + auction).header(HttpHeaders.AUTHORIZATION, "Bearer " + watcher))
                .andExpect(status().isNoContent());

        bid(bob, auction, 150);
        bid(carol, auction, 200);
        awaitNotifications();
        assertThat(types(bob)).containsExactly("OUTBID");
        assertThat(types(seller)).containsExactly("NEW_BID", "NEW_BID");
        assertThat(types(watcher)).containsExactly("WATCHED_BID", "WATCHED_BID");
        assertThat(types(carol)).isEmpty();

        jdbc.update("UPDATE auctions SET deadline = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(5)), auction);
        closer.run();
        awaitNotifications();

        assertThat(types(carol)).containsExactly("AUCTION_WON");
        assertThat(types(bob)).containsExactly("AUCTION_LOST", "OUTBID");
        assertThat(types(seller).get(0)).isEqualTo("AUCTION_SOLD");
        assertThat(types(watcher).get(0)).isEqualTo("AUCTION_ENDED");
        JsonNode won = json(carol, "/api/v1/users/me/notifications").get("items").get(0);
        assertThat(won.get("title").asText()).isEqualTo("¡Ganaste «Omega Seamaster»!");
        assertThat(won.get("targetType").asText()).isEqualTo("auction");
        assertThat(won.get("targetId").asLong()).isEqualTo(auction);

        // Reading: one, someone else's (404), then all.
        assertThat(json(bob, "/api/v1/users/me/notifications/unread-count").get("unread").asLong()).isEqualTo(2);
        long first = json(bob, "/api/v1/users/me/notifications").get("items").get(0).get("id").asLong();
        mockMvc.perform(post("/api/v1/users/me/notifications/" + first + "/read").header(HttpHeaders.AUTHORIZATION, "Bearer " + bob))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/users/me/notifications/" + first + "/read").header(HttpHeaders.AUTHORIZATION, "Bearer " + carol))
                .andExpect(status().isNotFound());
        assertThat(json(bob, "/api/v1/users/me/notifications/unread-count").get("unread").asLong()).isEqualTo(1);
        mockMvc.perform(post("/api/v1/users/me/notifications/read-all").header(HttpHeaders.AUTHORIZATION, "Bearer " + bob))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unread").value(0));
    }
}
