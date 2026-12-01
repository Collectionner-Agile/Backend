package pe.collectioneer.exchange.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import pe.collectioneer.catalog.interfaces.rest.PieceIntegrationSupport;
import pe.collectioneer.notification.application.usecase.NotificationProducer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HU07: proposing, accepting and rejecting exchanges through the API, on the real schema.
 * {@code owner} proposes with {@code piece}; {@code other} owns {@code wanted}.
 */
class ExchangeIntegrationTest extends PieceIntegrationSupport {

    @Autowired private NotificationProducer producer;

    private long wanted;

    @BeforeEach
    void publishTheWantedPiece() throws Exception {
        wanted = publish(other, "Wanted piece");
    }

    // --- HU07 scenario 1: sent and accepted -------------------------------------------------

    @Test
    @DisplayName("HU07-E1: a proposal commits only the offered piece and reaches the counterpart")
    void proposalIsSent() throws Exception {
        long exchange = body(propose(owner, piece, wanted, "¿Cambiamos?")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("pending"))
                .andExpect(jsonPath("$.proposerId").value(userId(owner)))
                .andExpect(jsonPath("$.proposerName").value(username(owner)))
                .andExpect(jsonPath("$.recipientId").value(userId(other)))
                .andExpect(jsonPath("$.recipientName").value(username(other)))
                .andExpect(jsonPath("$.offeredCollectibleId").value(piece))
                .andExpect(jsonPath("$.offeredName").value("Old name"))
                .andExpect(jsonPath("$.offeredImageUrl").value("https://example.org/a.jpg"))
                .andExpect(jsonPath("$.requestedCollectibleId").value(wanted))
                .andExpect(jsonPath("$.requestedName").value("Wanted piece"))
                .andExpect(jsonPath("$.requestedImageUrl").value((Object) null))
                .andExpect(jsonPath("$.message").value("¿Cambiamos?"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.resolvedAt").value((Object) null)))
                .get("id").asLong();

        assertCommitted(piece, exchange);
        assertFree(wanted);
        assertThat(notificationsOf(other, "EXCHANGE_PROPOSED", exchange)).isEqualTo(1);
        assertThat(notificationTypes(owner)).doesNotContain("EXCHANGE_PROPOSED");

        for (String participant : List.of(owner, other)) {
            JsonNode mine = body(send(participant, get("/api/v1/exchanges/mine"), "").andExpect(status().isOk()));
            assertThat(mine).hasSize(1);
            assertThat(mine.get(0).get("id").asLong()).isEqualTo(exchange);
            send(participant, get("/api/v1/exchanges/" + exchange), "").andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(exchange));
        }
    }

    @Test
    @DisplayName("HU07-E1: accepting swaps the owners, frees both pieces and tells the proposer")
    void acceptedExchangeSwapsThePieces() throws Exception {
        long exchange = proposed(owner, piece, wanted);
        long ownerId = userId(owner);
        long otherId = userId(other);

        send(other, post("/api/v1/exchanges/" + exchange + "/accept"), "").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("accepted"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty())
                .andExpect(jsonPath("$.proposerId").value(ownerId))
                .andExpect(jsonPath("$.recipientId").value(otherId));

        assertThat(piece(piece).get("ownerId").asLong()).isEqualTo(otherId);
        assertThat(piece(wanted).get("ownerId").asLong()).isEqualTo(ownerId);
        assertFree(piece);
        assertFree(wanted);
        assertThat(notificationsOf(owner, "EXCHANGE_ACCEPTED", exchange)).isEqualTo(1);
        send(owner, get("/api/v1/exchanges/" + exchange), "").andExpect(jsonPath("$.status").value("accepted"));
    }

    @Test
    @DisplayName("HU07-E1: my exchanges come newest first, whether I proposed or received them")
    void mineIsNewestFirst() throws Exception {
        long second = publish(owner, "Second piece");
        long theirs = publish(other, "Their second piece");
        long first = proposed(owner, piece, wanted);
        long later = proposed(other, theirs, second);

        JsonNode mine = body(send(owner, get("/api/v1/exchanges/mine"), "").andExpect(status().isOk()));

        assertThat(mine).hasSize(2);
        assertThat(mine.get(0).get("id").asLong()).isEqualTo(later);
        assertThat(mine.get(1).get("id").asLong()).isEqualTo(first);
        assertThat(body(send(register("third"), get("/api/v1/exchanges/mine"), ""))).isEmpty();
    }

    // --- HU07 scenario 2: rejected by the counterpart ---------------------------------------

    @Test
    @DisplayName("HU07-E2: rejecting releases the offered piece, keeps the owners and tells the proposer")
    void rejectedExchange() throws Exception {
        long exchange = proposed(owner, piece, wanted);

        send(other, post("/api/v1/exchanges/" + exchange + "/reject"), "").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("rejected"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

        assertFree(piece);
        assertThat(piece(piece).get("ownerId").asLong()).isEqualTo(userId(owner));
        assertThat(piece(wanted).get("ownerId").asLong()).isEqualTo(userId(other));
        assertThat(notificationsOf(owner, "EXCHANGE_REJECTED", exchange)).isEqualTo(1);
        for (String action : List.of("accept", "reject")) {
            send(other, post("/api/v1/exchanges/" + exchange + "/" + action), "").andExpect(status().isConflict())
                    .andExpect(jsonPath("$.errorCode").value("EXCHANGE_NOT_PENDING"));
        }
        send(owner, post("/api/v1/exchanges/" + exchange + "/cancel"), "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EXCHANGE_NOT_PENDING"));
    }

    @Test
    @DisplayName("HU07-E2: the proposer cancels, the piece is released and the other side is told")
    void cancelledExchange() throws Exception {
        long exchange = proposed(owner, piece, wanted);

        send(owner, post("/api/v1/exchanges/" + exchange + "/cancel"), "").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("cancelled"))
                .andExpect(jsonPath("$.resolvedAt").isNotEmpty());

        assertFree(piece);
        assertThat(notificationsOf(other, "EXCHANGE_CANCELLED", exchange)).isEqualTo(1);
        assertThat(notificationTypes(owner)).doesNotContain("EXCHANGE_CANCELLED");
        send(other, post("/api/v1/exchanges/" + exchange + "/accept"), "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EXCHANGE_NOT_PENDING"));
        // The piece can be offered again.
        proposed(owner, piece, wanted);
    }

    @Test
    @DisplayName("HU07-E2: only the recipient answers, only the proposer cancels, only participants look")
    void permissions() throws Exception {
        String third = register("third");
        long exchange = proposed(owner, piece, wanted);

        for (String action : List.of("accept", "reject")) {
            for (String intruder : List.of(owner, third)) {
                send(intruder, post("/api/v1/exchanges/" + exchange + "/" + action), "")
                        .andExpect(status().isForbidden());
            }
        }
        for (String intruder : List.of(other, third)) {
            send(intruder, post("/api/v1/exchanges/" + exchange + "/cancel"), "").andExpect(status().isForbidden());
        }
        send(third, get("/api/v1/exchanges/" + exchange), "").andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/exchanges/" + exchange)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/exchanges/mine")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/exchanges/" + exchange + "/accept")).andExpect(status().isUnauthorized());
        send(owner, get("/api/v1/exchanges/999999"), "").andExpect(status().isNotFound());
        send(owner, post("/api/v1/exchanges/999999/accept"), "").andExpect(status().isNotFound());
        assertCommitted(piece, exchange);
    }

    // --- HU07 scenario 3: blocked because a piece is committed ------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"sale", "auction"})
    @DisplayName("HU07-E3: a piece on sale or at auction cannot be offered")
    void offeredPieceCommitted(String process) throws Exception {
        listAs(process).andExpect(status().isCreated());

        propose(owner, piece, wanted, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EXCHANGE_PIECE_COMMITTED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"sale", "auction"})
    @DisplayName("HU07-E3: a piece on sale or at auction cannot be asked for")
    void requestedPieceCommitted(String process) throws Exception {
        listAs(process).andExpect(status().isCreated());

        propose(other, wanted, piece, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EXCHANGE_PIECE_COMMITTED"));
        assertFree(wanted);
    }

    @Test
    @DisplayName("HU07-E3: a piece offered in a pending exchange cannot be offered again or asked for")
    void pieceCommittedToAnExchange() throws Exception {
        String third = register("third");
        long thirds = publish(third, "Third's piece");
        long exchange = proposed(owner, piece, wanted);

        propose(owner, piece, thirds, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EXCHANGE_PIECE_COMMITTED"));
        propose(third, thirds, piece, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EXCHANGE_PIECE_COMMITTED"));
        assertCommitted(piece, exchange);
        assertFree(thirds);
    }

    @Test
    @DisplayName("HU07-E3: proposing does not lock the requested piece, so others can ask for it too")
    void requestedPieceStaysFree() throws Exception {
        String third = register("third");
        proposed(owner, piece, wanted);

        proposed(third, publish(third, "Third's piece"), wanted);

        assertFree(wanted);
        send(other, put("/api/v1/collectibles/" + wanted),
                "{\"name\":\"Renamed\",\"description\":\"x\",\"value\":1}").andExpect(status().isOk());
    }

    @Test
    @DisplayName("HU07-E3: a committed piece cannot be edited, deleted, sold or auctioned")
    void guardsCoverTheExchange() throws Exception {
        long exchange = proposed(owner, piece, wanted);

        send(owner, put("/api/v1/collectibles/" + piece), "{\"name\":\"New\",\"description\":\"x\",\"value\":1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CANNOT_EDIT_PIECE_IN_PROCESS"));
        send(owner, delete("/api/v1/collectibles/" + piece), "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CANNOT_DELETE_ACTIVE_AUCTION_COLLECTIBLE"));
        for (String process : List.of("sale", "auction")) {
            listAs(process).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorCode").value("ALREADY_IN_PROCESS"));
        }
        assertCommitted(piece, exchange);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM auctions WHERE collectible_id = ?", Integer.class, piece))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sales WHERE collectible_id = ?", Integer.class, piece))
                .isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"sale", "auction"})
    @DisplayName("HU07-E3: accepting fails while the requested piece is listed, and the exchange stays pending")
    void requestedPieceListedLater(String process) throws Exception {
        long exchange = proposed(other, wanted, piece);
        long listing = body(listAs(process).andExpect(status().isCreated())).get("id").asLong();

        send(owner, post("/api/v1/exchanges/" + exchange + "/accept"), "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EXCHANGE_PIECE_COMMITTED"));

        send(owner, get("/api/v1/exchanges/" + exchange), "").andExpect(jsonPath("$.status").value("pending"));
        assertCommitted(wanted, exchange);
        assertThat(piece(piece).get("ownerId").asLong()).isEqualTo(userId(owner));

        if (process.equals("sale")) {
            send(owner, post("/api/v1/sales/" + listing + "/cancel"), "").andExpect(status().isOk());
        } else {
            send(owner, delete("/api/v1/auctions/" + listing), "").andExpect(status().isNoContent());
        }
        send(owner, post("/api/v1/exchanges/" + exchange + "/accept"), "").andExpect(status().isOk());
    }

    @Test
    @DisplayName("HU07-E3: accepting fails if the requested piece is offered in another exchange meanwhile")
    void requestedPieceOfferedLater() throws Exception {
        String third = register("third");
        long exchange = proposed(other, wanted, piece);
        proposed(owner, piece, publish(third, "Third's piece"));

        send(owner, post("/api/v1/exchanges/" + exchange + "/accept"), "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EXCHANGE_PIECE_COMMITTED"));
    }

    // --- HU07 rules of the proposal ---------------------------------------------------------

    @Test
    @DisplayName("HU07: only an own piece is offered, for someone else's piece")
    void ownershipRules() throws Exception {
        long second = publish(owner, "Second piece");

        propose(owner, piece, second, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("EXCHANGE_OWN_PIECE"));
        propose(owner, piece, piece, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("EXCHANGE_OWN_PIECE"));
        propose(owner, wanted, piece, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("EXCHANGE_NOT_OWNER"));
        propose(owner, piece, 999999, null).andExpect(status().isNotFound());
        propose(owner, 999999, wanted, null).andExpect(status().isNotFound());
        assertFree(piece);
    }

    @Test
    @DisplayName("HU07: both pieces are required, the message holds 500 characters, and a session is needed")
    void requestValidation() throws Exception {
        send(owner, post("/api/v1/exchanges"), "{\"offeredCollectibleId\":" + piece + "}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        propose(owner, piece, wanted, "x".repeat(501)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        mockMvc.perform(post("/api/v1/exchanges").contentType("application/json")
                        .content("{\"offeredCollectibleId\":" + piece + ",\"requestedCollectibleId\":" + wanted + "}"))
                .andExpect(status().isUnauthorized());
        propose(owner, piece, wanted, "x".repeat(500)).andExpect(status().isCreated());
    }

    // --- HU07 what happens to the other proposals -------------------------------------------

    @Test
    @DisplayName("HU07-E1: accepting cancels every other pending exchange with either piece and tells its proposer")
    void acceptingCancelsTheRest() throws Exception {
        String third = register("third");
        String fourth = register("fourth");
        long thirds = publish(third, "Third's piece");
        long fourths = publish(fourth, "Fourth's piece");
        long unrelated = publish(other, "Unrelated piece");
        // Both asked before the piece they want was committed.
        long forWanted = proposed(third, thirds, wanted);
        long forOffered = proposed(fourth, fourths, piece);
        long accepted = proposed(owner, piece, wanted);
        String fifth = register("fifth");
        long untouched = proposed(fifth, publish(fifth, "Fifth's piece"), unrelated);

        send(other, post("/api/v1/exchanges/" + accepted + "/accept"), "").andExpect(status().isOk());

        assertStatus(forWanted, third, "cancelled");
        assertStatus(forOffered, fourth, "cancelled");
        assertFree(thirds);
        assertFree(fourths);
        assertThat(notificationsOf(third, "EXCHANGE_CANCELLED", forWanted)).isEqualTo(1);
        assertThat(notificationsOf(fourth, "EXCHANGE_CANCELLED", forOffered)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM exchanges WHERE id = ?", String.class, untouched))
                .isEqualTo("PENDING");
        assertThat(piece(thirds).get("ownerId").asLong()).isEqualTo(userId(third));
    }

    @Test
    @DisplayName("HU07: deleting a requested piece cancels the proposals for it and frees what was offered")
    void requestedPieceDeleted() throws Exception {
        long exchange = proposed(owner, piece, wanted);

        send(other, delete("/api/v1/collectibles/" + wanted), "").andExpect(status().isNoContent());

        assertFree(piece);
        send(owner, get("/api/v1/exchanges/" + exchange), "").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("cancelled"))
                .andExpect(jsonPath("$.requestedCollectibleId").value(wanted))
                .andExpect(jsonPath("$.requestedName").value("Wanted piece"))
                .andExpect(jsonPath("$.requestedImageUrl").value((Object) null));
        assertThat(notificationsOf(owner, "EXCHANGE_CANCELLED", exchange)).isEqualTo(1);
    }

    @Test
    @DisplayName("HU07: selling the requested piece to someone else cancels the proposals for it")
    void requestedPieceSold() throws Exception {
        String buyer = register("buyer");
        long exchange = proposed(other, wanted, piece);
        long sale = body(listAs("sale").andExpect(status().isCreated())).get("id").asLong();
        send(buyer, post("/api/v1/sales/" + sale + "/purchase"), "").andExpect(status().isOk());
        send(owner, post("/api/v1/sales/" + sale + "/confirm-delivery"), "").andExpect(status().isOk());
        assertCommitted(wanted, exchange);

        send(buyer, post("/api/v1/sales/" + sale + "/confirm-receipt"), "").andExpect(status().isOk());

        assertStatus(exchange, other, "cancelled");
        assertFree(wanted);
        assertFree(piece);
        assertThat(notificationsOf(other, "EXCHANGE_CANCELLED", exchange)).isEqualTo(1);
    }

    @Test
    @DisplayName("HU07: an exchanged piece can later be deleted without losing the history")
    void historySurvivesDeletion() throws Exception {
        long exchange = proposed(owner, piece, wanted);
        send(other, post("/api/v1/exchanges/" + exchange + "/accept"), "").andExpect(status().isOk());

        send(other, delete("/api/v1/collectibles/" + piece), "").andExpect(status().isNoContent());

        send(owner, get("/api/v1/exchanges/" + exchange), "").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("accepted"))
                .andExpect(jsonPath("$.offeredCollectibleId").value(piece))
                .andExpect(jsonPath("$.offeredName").value("Old name"));
    }

    // --- HU07 account deletion --------------------------------------------------------------

    @Test
    @DisplayName("HU07: deleting the proposer's account cancels the exchange and tells the recipient")
    void proposerLeaves() throws Exception {
        long exchange = proposed(owner, piece, wanted);

        deleteAccount(owner);

        assertStatus(exchange, other, "cancelled");
        assertFree(piece);
        assertThat(notificationsOf(other, "EXCHANGE_CANCELLED", exchange)).isEqualTo(1);
        send(other, get("/api/v1/exchanges/" + exchange), "")
                .andExpect(jsonPath("$.proposerName").value(org.hamcrest.Matchers.startsWith("cuenta_eliminada_")));
    }

    @Test
    @DisplayName("HU07: deleting the recipient's account releases the offered piece and tells the proposer")
    void recipientLeaves() throws Exception {
        long exchange = proposed(owner, piece, wanted);

        deleteAccount(other);

        assertStatus(exchange, owner, "cancelled");
        assertFree(piece);
        assertThat(notificationsOf(owner, "EXCHANGE_CANCELLED", exchange)).isEqualTo(1);
        // Nobody is left to answer for that piece.
        propose(owner, piece, wanted, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("EXCHANGE_OWNER_UNAVAILABLE"));
        assertFree(piece);
    }

    // --- HU07 overlapping operations --------------------------------------------------------

    @Test
    @DisplayName("HU07: two proposals for the same piece accepted at once: one wins, the pieces move once")
    void twoAcceptancesAtOnce() throws Exception {
        String third = register("third");
        long thirds = publish(third, "Third's piece");
        long first = proposed(owner, piece, wanted);
        long second = proposed(third, thirds, wanted);

        both(() -> accept(other, first), 200, () -> accept(other, second), 409);

        assertStatus(first, other, "accepted");
        assertStatus(second, other, "cancelled");
        assertThat(piece(piece).get("ownerId").asLong()).isEqualTo(userId(other));
        assertThat(piece(wanted).get("ownerId").asLong()).isEqualTo(userId(owner));
        assertThat(piece(thirds).get("ownerId").asLong()).isEqualTo(userId(third));
        assertFree(piece);
        assertFree(wanted);
        assertFree(thirds);
    }

    @Test
    @DisplayName("HU07: many acceptances of the same wanted piece sent together accept exactly one")
    void manyAcceptancesTogether() throws Exception {
        List<Long> exchanges = new ArrayList<>();
        List<Long> offered = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String proposer = register("racer" + i);
            long theirs = publish(proposer, "Racer piece " + i);
            offered.add(theirs);
            exchanges.add(proposed(proposer, theirs, wanted));
        }

        List<Integer> statuses = simultaneously(exchanges.stream()
                .<Callable<ResultActions>>map(id -> () -> accept(other, id)).toList());

        assertThat(statuses).containsExactlyInAnyOrder(200, 409, 409, 409);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM exchanges WHERE requested_collectible_id = ? "
                + "AND status = 'ACCEPTED'", Integer.class, wanted)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM exchanges WHERE requested_collectible_id = ? "
                + "AND status = 'CANCELLED'", Integer.class, wanted)).isEqualTo(3);
        long recipient = userId(other);
        assertThat(offered.stream().filter(id -> ownerOf(id) == recipient).count()).isEqualTo(1);
        for (long id : offered) assertFree(id);
        assertFree(wanted);
    }

    @Test
    @DisplayName("HU07: a sale of the requested piece opened while it is being accepted loses")
    void saleDuringAcceptance() throws Exception {
        long exchange = proposed(other, wanted, piece);

        both(() -> accept(owner, exchange), 200, () -> listAs("sale"), 403);

        assertThat(piece(piece).get("ownerId").asLong()).isEqualTo(userId(other));
        assertFree(piece);
    }

    @Test
    @DisplayName("HU07: accepting while the requested piece is being put on sale is refused")
    void acceptanceDuringSale() throws Exception {
        long exchange = proposed(other, wanted, piece);

        both(() -> listAs("sale"), 201, () -> accept(owner, exchange), 409);

        assertStatus(exchange, owner, "pending");
        assertThat(piece(piece).get("ownerId").asLong()).isEqualTo(userId(owner));
        assertThat(piece(piece).get("saleId").isNull()).isFalse();
    }

    @Test
    @DisplayName("HU07: two proposals offering the same piece at once: only one commits it")
    void twoProposalsAtOnce() throws Exception {
        long second = publish(other, "Second wanted");

        both(() -> propose(owner, piece, wanted, null), 201, () -> propose(owner, piece, second, null), 409);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM exchanges WHERE offered_collectible_id = ?",
                Integer.class, piece)).isEqualTo(1);
    }

    @Test
    @DisplayName("HU07: an acceptance that arrives while the proposer cancels is refused")
    void acceptanceDuringCancellation() throws Exception {
        long exchange = proposed(owner, piece, wanted);

        both(() -> send(owner, post("/api/v1/exchanges/" + exchange + "/cancel"), ""), 200,
                () -> accept(other, exchange), 409);

        assertStatus(exchange, owner, "cancelled");
        assertThat(piece(wanted).get("ownerId").asLong()).isEqualTo(userId(other));
        assertFree(piece);
    }

    @Test
    @DisplayName("HU07: a cancellation that arrives while the exchange is accepted is refused")
    void cancellationDuringAcceptance() throws Exception {
        long exchange = proposed(owner, piece, wanted);

        both(() -> accept(other, exchange), 200,
                () -> send(owner, post("/api/v1/exchanges/" + exchange + "/cancel"), ""), 409);

        assertStatus(exchange, owner, "accepted");
        assertThat(piece(wanted).get("ownerId").asLong()).isEqualTo(userId(owner));
    }

    // --- helpers ----------------------------------------------------------------------------

    private ResultActions propose(String bearer, long offered, long requested, String message) throws Exception {
        String text = message == null ? "" : ",\"message\":\"" + message + "\"";
        return send(bearer, post("/api/v1/exchanges"),
                "{\"offeredCollectibleId\":" + offered + ",\"requestedCollectibleId\":" + requested + text + "}");
    }

    private long proposed(String bearer, long offered, long requested) throws Exception {
        return body(propose(bearer, offered, requested, null).andExpect(status().isCreated())).get("id").asLong();
    }

    private ResultActions accept(String bearer, long exchange) throws Exception {
        return send(bearer, post("/api/v1/exchanges/" + exchange + "/accept"), "");
    }

    private long publish(String bearer, String name) throws Exception {
        return body(send(bearer, post("/api/v1/collectibles"),
                "{\"name\":\"" + name + "\",\"description\":\"x\",\"communityId\":" + community
                        + ",\"value\":50,\"category\":\"Relojes\"}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private JsonNode piece(long id) throws Exception {
        return body(mockMvc.perform(get("/api/v1/collectibles/" + id)).andExpect(status().isOk()));
    }

    private long ownerOf(long id) {
        return jdbc.queryForObject("SELECT owner_id FROM collectibles WHERE id = ?", Long.class, id);
    }

    private long userId(String bearer) throws Exception {
        return body(send(bearer, get("/api/v1/auth/me"), "").andExpect(status().isOk())).get("id").asLong();
    }

    private String username(String bearer) throws Exception {
        return body(send(bearer, get("/api/v1/auth/me"), "").andExpect(status().isOk())).get("username").asText();
    }

    private void deleteAccount(String bearer) throws Exception {
        send(bearer, post("/api/v1/auth/delete-account"), "{\"currentPassword\":\"" + PASSWORD + "\"}")
                .andExpect(status().isNoContent());
    }

    private void assertStatus(long exchange, String participant, String expected) throws Exception {
        send(participant, get("/api/v1/exchanges/" + exchange), "").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(expected));
    }

    private void assertFree(long id) throws Exception {
        JsonNode now = piece(id);
        assertThat(now.get("isLinkedToProcess").asBoolean()).as("linked").isFalse();
        assertThat(now.get("exchangeId").isNull()).as("exchangeId").isTrue();
    }

    private void assertCommitted(long id, long exchange) throws Exception {
        JsonNode now = piece(id);
        assertThat(now.get("isLinkedToProcess").asBoolean()).as("linked").isTrue();
        assertThat(now.get("exchangeId").asLong()).as("exchangeId").isEqualTo(exchange);
    }

    private JsonNode notifications(String bearer) throws Exception {
        // Written in the background, after the request answers.
        assertThat(producer.awaitPending(Duration.ofSeconds(10))).isTrue();
        return body(send(bearer, get("/api/v1/users/me/notifications?size=50"), "").andExpect(status().isOk()))
                .get("items");
    }

    private List<String> notificationTypes(String bearer) throws Exception {
        List<String> types = new ArrayList<>();
        notifications(bearer).forEach(n -> types.add(n.get("type").asText()));
        return types;
    }

    private long notificationsOf(String bearer, String type, long exchange) throws Exception {
        long found = 0;
        for (JsonNode n : notifications(bearer)) {
            if (n.get("type").asText().equals(type) && n.get("targetType").asText().equals("exchange")
                    && n.get("targetId").asLong() == exchange) {
                found++;
            }
        }
        return found;
    }

    /** Overlaps two requests and checks that each was answered as if it had run alone, in turn. */
    private void both(Callable<ResultActions> first, int firstStatus, Callable<ResultActions> second, int secondStatus)
            throws Exception {
        var results = overlap(first, second);
        assertThat(results.first().andReturn().getResponse().getStatus()).as("first").isEqualTo(firstStatus);
        assertThat(results.second().andReturn().getResponse().getStatus()).as("second").isEqualTo(secondStatus);
    }

    /** Releases all the requests at the same moment and returns the status of each. */
    private List<Integer> simultaneously(List<Callable<ResultActions>> requests) throws Exception {
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var threads = java.util.concurrent.Executors.newFixedThreadPool(requests.size())) {
            var futures = requests.stream().map(request -> threads.submit(() -> {
                start.await();
                return request.call().andReturn().getResponse().getStatus();
            })).toList();
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (var future : futures) statuses.add(future.get(60, java.util.concurrent.TimeUnit.SECONDS));
            return statuses;
        }
    }
}
