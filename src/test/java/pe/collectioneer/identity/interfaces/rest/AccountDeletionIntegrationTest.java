package pe.collectioneer.identity.interfaces.rest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import pe.collectioneer.auction.application.usecase.CloseExpiredAuctionsUseCase;
import pe.collectioneer.catalog.interfaces.rest.PieceIntegrationSupport;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Deleting an account that has been used, on the schema production has: the personal data goes,
 * what the person published and the history others share stay under an anonymous account.
 */
class AccountDeletionIntegrationTest extends PieceIntegrationSupport {

    private static final String PNG = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhWMjWQAAAABJRU5ErkJggg==";

    @Autowired private CloseExpiredAuctionsUseCase closer;

    private ResultActions deleteAccount(String bearer) throws Exception {
        return send(bearer, post("/api/v1/auth/delete-account"), "{\"currentPassword\":\"" + PASSWORD + "\"}");
    }

    private ResultActions signIn(String username) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + PASSWORD + "\"}"));
    }

    private Map<String, Object> me(String bearer) throws Exception {
        long id = body(send(bearer, get("/api/v1/auth/me"), "").andExpect(status().isOk())).get("id").asLong();
        return jdbc.queryForMap("SELECT * FROM users WHERE id = ?", id);
    }

    private long openAuction() throws Exception {
        return body(listAs("auction").andExpect(status().isCreated())).get("id").asLong();
    }

    private void bid(String bearer, long auction) throws Exception {
        send(bearer, post("/api/v1/auctions/bids"), "{\"auctionId\":" + auction + ",\"amount\":60}")
                .andExpect(status().isCreated());
    }

    private void close(long auction) {
        jdbc.update("UPDATE auctions SET deadline = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(60)), auction);
        closer.run();
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + sql, Long.class, args);
    }

    private void assertAnonymous(Map<String, Object> before) throws Exception {
        Map<String, Object> after = jdbc.queryForMap("SELECT * FROM users WHERE id = ?", before.get("id"));
        assertThat((String) after.get("username")).matches("cuenta_eliminada_[0-9a-f]{8}");
        assertThat((String) after.get("email")).isEqualTo(after.get("username") + "@eliminada.invalid");
        assertThat(after)
                .containsEntry("name", "Cuenta eliminada")
                .containsEntry("password_hash", null)
                .containsEntry("avatar_url", null)
                .containsEntry("bio", null)
                .containsEntry("location", null);
        signIn((String) before.get("username")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"note", "comment", "review", "bid on a closed auction"})
    @DisplayName("An account with a single kind of activity can be deleted, and what it wrote stays")
    void deletesAnAccountWithActivity(String activity) throws Exception {
        String person = register("active");
        Map<String, Object> before = me(person);
        String table;
        switch (activity) {
            case "note" -> {
                table = "posts WHERE author_id = ?";
                send(person, post("/api/v1/communities/" + community + "/join"), "{}").andExpect(status().is2xxSuccessful());
                send(person, post("/api/v1/posts"),
                        "{\"communityId\":" + community + ",\"title\":\"Nota\",\"content\":\"Texto de la nota\"}")
                        .andExpect(status().isCreated());
            }
            case "comment" -> {
                table = "comments WHERE author_id = ?";
                send(person, post("/api/v1/collectibles/" + piece + "/comments"), "{\"body\":\"Linda pieza\"}")
                        .andExpect(status().isCreated());
            }
            case "review" -> {
                table = "reviews WHERE reviewer_id = ?";
                send(person, post("/api/v1/collectibles/" + piece + "/reviews"),
                        "{\"collectibleId\":" + piece + ",\"content\":\"Buena\",\"rating\":4}")
                        .andExpect(status().isCreated());
            }
            default -> {
                table = "bids WHERE bidder_id = ?";
                long auction = openAuction();
                bid(person, auction);
                close(auction);
            }
        }

        deleteAccount(person).andExpect(status().isNoContent());

        assertAnonymous(before);
        assertThat(count(table, before.get("id"))).as("kept").isEqualTo(1);
        send(person, get("/api/v1/auth/me"), "").andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("An owner's pieces, photos and finished auctions stay, signed by the anonymous account")
    void keepsWhatAnOwnerPublished() throws Exception {
        Map<String, Object> before = me(owner);
        send(owner, post("/api/v1/media/upload"),
                "{\"mediaName\":\"a.png\",\"contentType\":\"image/png\",\"attachedToType\":\"collectible\",\"attachedToId\":"
                        + piece + ",\"content\":\"" + PNG + "\"}").andExpect(status().isCreated());
        long auction = openAuction();
        close(auction);

        deleteAccount(owner).andExpect(status().isNoContent());

        assertAnonymous(before);
        assertThat(count("media_assets WHERE uploader_id = ?", before.get("id"))).isEqualTo(1);
        assertThat(current().get("ownerId").asLong()).isEqualTo(before.get("id"));
        String shown = mockMvc.perform(get("/api/v1/auctions/" + auction)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(shown).contains("cuenta_eliminada_").doesNotContain((String) before.get("username"));
    }

    @Test
    @DisplayName("The username and email are free again")
    void freesTheNameAndEmail() throws Exception {
        String person = register("returning");
        long first = ((Number) me(person).get("id")).longValue();
        deleteAccount(person).andExpect(status().isNoContent());

        String again = register("returning");

        assertThat(((Number) me(again).get("id")).longValue()).isNotEqualTo(first);
    }

    @Test
    @DisplayName("Private data is removed even though the account row stays")
    void removesPrivateData() throws Exception {
        String person = register("private");
        long id = ((Number) me(person).get("id")).longValue();
        send(person, post("/api/v1/communities/" + community + "/join"), "{}").andExpect(status().is2xxSuccessful());
        int members = jdbc.queryForObject("SELECT member_count FROM communities WHERE id = ?", Integer.class, community);
        long auction = openAuction();
        Timestamp later = Timestamp.from(Instant.now().plusSeconds(3600));
        UUID analysis = UUID.randomUUID();
        jdbc.update("INSERT INTO favorites (user_id, collectible_id) VALUES (?, ?)", id, piece);
        jdbc.update("INSERT INTO auction_watches (user_id, auction_id) VALUES (?, ?)", id, auction);
        jdbc.update("INSERT INTO notifications (user_id, type, title, body) VALUES (?, 'X', 't', 'b')", id);
        jdbc.update("INSERT INTO external_identities (user_id, provider, provider_subject) VALUES (?, 'google', ?)",
                id, "subject-" + id);
        jdbc.update("INSERT INTO oauth_login_tickets (token_hash, user_id, expires_at) VALUES (?, ?, ?)",
                "ticket-" + id, id, later);
        jdbc.update("INSERT INTO password_reset_tokens (user_id, token_hash, expires_at) VALUES (?, ?, ?)",
                id, "reset-" + id, later);
        jdbc.update("INSERT INTO recognition_analyses (id, user_id, detected, purchase_status, training_consent, analyzed_at) "
                + "VALUES (?, ?, TRUE, 'x', TRUE, CURRENT_TIMESTAMP)", analysis, id);
        jdbc.update("INSERT INTO recognition_training_images (analysis_id, mime_type, content) VALUES (?, 'image/png', ?)",
                analysis, new byte[]{1});
        jdbc.update("INSERT INTO recognition_feedback (analysis_id, verdict, submitted_at) VALUES (?, 'correct', CURRENT_TIMESTAMP)",
                analysis);
        jdbc.update("INSERT INTO recognition_usage (user_id, used_at) VALUES (?, CURRENT_TIMESTAMP)", id);
        jdbc.update("INSERT INTO recognition_idempotency (cache_key, user_id, response, expires_at) VALUES (?, ?, '{}', ?)",
                "key-" + id, id, later);

        deleteAccount(person).andExpect(status().isNoContent());

        for (String table : List.of("favorites", "auction_watches", "notifications", "external_identities",
                "oauth_login_tickets", "password_reset_tokens", "community_members", "recognition_analyses",
                "recognition_usage", "recognition_idempotency")) {
            assertThat(count(table + " WHERE user_id = ?", id)).as(table).isZero();
        }
        assertThat(count("recognition_training_images WHERE analysis_id = ?", analysis)).isZero();
        assertThat(count("recognition_feedback WHERE analysis_id = ?", analysis)).isZero();
        assertThat(jdbc.queryForObject("SELECT member_count FROM communities WHERE id = ?", Integer.class, community))
                .isEqualTo(members - 1);
    }

    @Test
    @DisplayName("Taking part in an open auction, as seller with bids or as bidder, has to wait for it to close")
    void waitsForOpenAuctions() throws Exception {
        String bidder = register("bidder");
        long auction = openAuction();
        bid(bidder, auction);

        for (String person : List.of(owner, bidder)) {
            Map<String, Object> before = me(person);
            deleteAccount(person)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorCode").value("ACCOUNT_HAS_OPEN_AUCTIONS"));
            assertThat(me(person)).containsEntry("username", before.get("username"));
        }
        assertThat(current().get("auctionId").asLong()).isEqualTo(auction);

        close(auction);
        deleteAccount(bidder).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("An open auction nobody bid on is cancelled and its piece released")
    void cancelsOpenAuctionsWithoutBids() throws Exception {
        long auction = openAuction();

        deleteAccount(owner).andExpect(status().isNoContent());

        assertThat(count("auctions WHERE id = ?", auction)).isZero();
        assertThat(current().get("isLinkedToProcess").asBoolean()).isFalse();
        assertThat(current().get("auctionId").isNull()).isTrue();
    }

    @Test
    @DisplayName("A bid arriving while the seller deletes the account is not wiped out")
    void keepsABidThatArrivesDuringDeletion() throws Exception {
        long auction = openAuction();

        var results = overlap(
                () -> send(other, post("/api/v1/auctions/bids"), "{\"auctionId\":" + auction + ",\"amount\":60}")
                        .andReturn().getResponse().getStatus(),
                () -> deleteAccount(owner).andReturn().getResponse().getStatus());

        assertThat(results.first()).isEqualTo(201);
        assertThat(results.second()).isEqualTo(409);
        assertThat(count("bids WHERE auction_id = ?", auction)).isEqualTo(1);
        assertThat(me(owner).get("password_hash")).isNotNull();
    }
}
