package pe.collectioneer.auction.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import pe.collectioneer.auction.application.usecase.CloseExpiredAuctionsUseCase;
import pe.collectioneer.catalog.interfaces.rest.PieceIntegrationSupport;

import java.sql.Timestamp;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What happens to the piece once its auction ends, on the schema production has. */
class AuctionHandoverIntegrationTest extends PieceIntegrationSupport {

    private static final String EDIT =
            "{\"name\":\"New name\",\"description\":\"New\",\"value\":120,\"category\":\"Relojes\",\"eraYear\":1990}";

    @Autowired private CloseExpiredAuctionsUseCase closer;

    private long openAuction() throws Exception {
        return body(listAs("auction").andExpect(status().isCreated())).get("id").asLong();
    }

    private void bid(long auction, int amount) throws Exception {
        send(other, post("/api/v1/auctions/bids"), "{\"auctionId\":" + auction + ",\"amount\":" + amount + "}")
                .andExpect(status().isCreated());
    }

    private void close(long auction) {
        jdbc.update("UPDATE auctions SET deadline = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(60)), auction);
        closer.run();
        assertThat(jdbc.queryForObject("SELECT closed_at IS NOT NULL FROM auctions WHERE id = ?", Boolean.class, auction))
                .as("auction settled").isTrue();
    }

    private ResultActions act(String bearer, long sale, String action) throws Exception {
        return send(bearer, post("/api/v1/sales/" + sale + "/" + action), "{}");
    }

    private long userId(String bearer) throws Exception {
        return body(send(bearer, get("/api/v1/auth/me"), "")).get("id").asLong();
    }

    private long soldAuctionHandover() throws Exception {
        long auction = openAuction();
        bid(auction, 80);
        close(auction);
        JsonNode sold = current();
        assertThat(sold.get("saleId").isNull()).as("the winner's sale").isFalse();
        return sold.get("saleId").asLong();
    }

    @Test
    @DisplayName("A won auction leaves the piece reserved for the winner at the winning bid")
    void wonAuctionBecomesAReservedSale() throws Exception {
        long sale = soldAuctionHandover();

        JsonNode now = current();
        assertThat(now.get("auctionId").isNull()).isTrue();
        assertThat(now.get("isLinkedToProcess").asBoolean()).isTrue();
        assertThat(now.get("ownerId").asLong()).isEqualTo(userId(owner));
        send(other, get("/api/v1/sales/mine?role=buyer"), "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(sale))
                .andExpect(jsonPath("$[0].status").value("reserved"))
                .andExpect(jsonPath("$[0].price").value(80.0))
                .andExpect(jsonPath("$[0].buyerId").value(userId(other)))
                .andExpect(jsonPath("$[0].sellerId").value(userId(owner)));
    }

    @Test
    @DisplayName("Once both confirm, the piece is the winner's and they can edit and list it")
    void confirmedHandoverGivesThePieceToTheWinner() throws Exception {
        long sale = soldAuctionHandover();

        act(owner, sale, "confirm-delivery").andExpect(status().isOk());
        act(other, sale, "confirm-receipt").andExpect(status().isOk());

        assertThat(current().get("ownerId").asLong()).isEqualTo(userId(other));
        assertThat(current().get("isLinkedToProcess").asBoolean()).isFalse();
        send(other, put("/api/v1/collectibles/" + piece), EDIT).andExpect(status().isOk());
        send(other, post("/api/v1/auctions"), "{\"collectibleId\":" + piece + ",\"startingPrice\":90,\"durationHours\":24}")
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Calling it off before any confirmation frees the piece for its owner")
    void cancelledHandoverFreesThePiece() throws Exception {
        long sale = soldAuctionHandover();

        act(other, sale, "cancel").andExpect(status().isOk());

        assertThat(current().get("ownerId").asLong()).isEqualTo(userId(owner));
        assertThat(current().get("isLinkedToProcess").asBoolean()).isFalse();
        send(owner, put("/api/v1/collectibles/" + piece), EDIT).andExpect(status().isOk());
        listAs("auction").andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Deleting an old auction without bids does not free a piece that is listed again")
    void deletingAnOldAuctionKeepsTheNewListing() throws Exception {
        long old = openAuction();
        close(old);
        long sale = body(listAs("sale").andExpect(status().isCreated())).get("id").asLong();

        send(owner, delete("/api/v1/auctions/" + old), "");

        assertThat(current().get("isLinkedToProcess").asBoolean()).isTrue();
        assertThat(current().get("saleId").asLong()).isEqualTo(sale);
    }

    @Test
    @DisplayName("A piece with auction history is refused for deletion with a reason, not a server error")
    void deletingAPieceWithAuctionHistoryExplainsWhy() throws Exception {
        close(openAuction());

        send(owner, delete("/api/v1/collectibles/" + piece), "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("PIECE_HAS_AUCTION_HISTORY"));
    }
}
