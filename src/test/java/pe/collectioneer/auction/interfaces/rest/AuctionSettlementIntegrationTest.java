package pe.collectioneer.auction.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.test.web.servlet.MockMvc;
import pe.collectioneer.auction.application.usecase.CloseExpiredAuctionsUseCase;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;
import pe.collectioneer.shared.domain.AuctionClosed;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Auctions end on their own: expired ones are settled, the winner is fixed and announced. */
@SpringBootTest(properties = "auctions.settlement.enabled=false")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class AuctionSettlementIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CloseExpiredAuctionsUseCase closer;
    @Autowired private Announcements announcements;

    /** Collects the AuctionClosed events the application publishes. */
    static class Announcements {
        final List<AuctionClosed> closed = new CopyOnWriteArrayList<>();

        @EventListener
        void on(AuctionClosed event) {
            closed.add(event);
        }
    }

    @TestConfiguration
    static class Listening {
        @Bean
        Announcements announcements() {
            return new Announcements();
        }
    }

    private String seller;
    private String alice;
    private String bob;

    @BeforeEach
    void setUp() throws Exception {
        seller = register("seller");
        alice = register("alice");
        bob = register("bob");
    }

    private String register(String username) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(username, username + "@collectioneer.pe", "Password123!", username);
        String body = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    private JsonNode json(String body) throws Exception {
        return objectMapper.readTree(body);
    }

    private long piece(String name) throws Exception {
        return json(mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"description\":\"x\",\"communityId\":1,\"value\":100,\"category\":\"Relojes\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private long auction(long piece) throws Exception {
        return json(mockMvc.perform(post("/api/v1/auctions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"collectibleId\":" + piece + ",\"startingPrice\":100,\"durationHours\":1}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private void bid(String bearer, long auction, int amount) throws Exception {
        mockMvc.perform(post("/api/v1/auctions/bids")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"auctionId\":" + auction + ",\"amount\":" + amount + "}"))
                .andExpect(status().isCreated());
    }

    /** What the clock would do: the deadline passes. */
    private void expire(long auction) {
        jdbc.update("UPDATE auctions SET deadline = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(60)), auction);
    }

    private JsonNode fetch(long auction) throws Exception {
        return json(mockMvc.perform(get("/api/v1/auctions/" + auction))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @Test
    @DisplayName("An expired auction closes with the highest bidder as winner; the piece stays in its sale")
    void sold() throws Exception {
        long piece = piece("Omega Speedmaster");
        long auction = auction(piece);
        bid(alice, auction, 150);
        bid(bob, auction, 200);
        assertThat(fetch(auction).get("status").asText()).isEqualTo("open");

        expire(auction);
        // Between the deadline and the settlement run: no longer open for bids, no winner yet.
        JsonNode pending = fetch(auction);
        assertThat(pending.get("isOpen").asBoolean()).isFalse();
        assertThat(pending.get("winnerId").isNull()).isTrue();

        CloseExpiredAuctionsUseCase.Run run = closer.run();
        assertThat(run.settled()).isEqualTo(1);

        JsonNode closed = fetch(auction);
        assertThat(closed.get("status").asText()).isEqualTo("closed");
        assertThat(closed.get("closedAt").isNull()).isFalse();
        assertThat(closed.get("winnerName").asText()).isEqualTo("bob");
        assertThat(closed.get("winningBid").decimalValue()).isEqualByComparingTo("200");
        assertThat(jdbc.queryForObject("SELECT is_linked_to_process FROM collectibles WHERE id = ?", Boolean.class, piece)).isTrue();

        assertThat(announcements.closed).singleElement().satisfies(event -> {
            assertThat(event.sold()).isTrue();
            assertThat(event.bidderIds()).hasSize(2);
        });
        assertThat(closer.run().due()).as("settled only once").isZero();

        // The winner finds it among their won auctions; anonymous users cannot list anyone's.
        mockMvc.perform(get("/api/v1/auctions/mine").param("role", "won").header(HttpHeaders.AUTHORIZATION, "Bearer " + bob))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(auction));
        mockMvc.perform(get("/api/v1/auctions/mine").param("role", "won").header(HttpHeaders.AUTHORIZATION, "Bearer " + alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/auctions/mine")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Without bids the auction closes unsold and the owner can list the piece again")
    void unsold() throws Exception {
        long piece = piece("Lego Millennium Falcon");
        long auction = auction(piece);
        expire(auction);

        closer.run();

        JsonNode closed = fetch(auction);
        assertThat(closed.get("status").asText()).isEqualTo("closed");
        assertThat(closed.get("winnerId").isNull()).isTrue();
        assertThat(jdbc.queryForObject("SELECT is_linked_to_process FROM collectibles WHERE id = ?", Boolean.class, piece)).isFalse();
        auction(piece); // relisting works
    }

    @Test
    @DisplayName("Listing auctions keeps working once some have expired (they used to fail to load)")
    void listingWithExpiredAuctions() throws Exception {
        long auction = auction(piece("Nintendo 64"));
        expire(auction);
        mockMvc.perform(get("/api/v1/auctions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("closed"));
        mockMvc.perform(post("/api/v1/auctions/bids")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"auctionId\":" + auction + ",\"amount\":500}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("AUCTION_CLOSED"));
    }
}
