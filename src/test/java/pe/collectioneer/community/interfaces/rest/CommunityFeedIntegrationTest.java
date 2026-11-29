package pe.collectioneer.community.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pe.collectioneer.auction.application.usecase.CloseExpiredAuctionsUseCase;
import pe.collectioneer.catalog.interfaces.rest.PieceIntegrationSupport;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What a community feed says to open for each of its items. */
class CommunityFeedIntegrationTest extends PieceIntegrationSupport {

    @Autowired private CloseExpiredAuctionsUseCase closer;

    /** The feed entries about this test's piece (its name is "Old name"). */
    private List<JsonNode> aboutThePiece() throws Exception {
        JsonNode feed = body(mockMvc.perform(get("/api/v1/communities/" + community + "/feed")).andExpect(status().isOk()));
        List<JsonNode> found = new ArrayList<>();
        feed.forEach(item -> {
            if (item.get("title").asText().equals("Old name")) found.add(item);
        });
        return found;
    }

    private long openAuction() throws Exception {
        return body(listAs("auction").andExpect(status().isCreated())).get("id").asLong();
    }

    /** Auction ids that differ from piece ids, as they do after any real use. */
    private void moveAuctionIdsAway() {
        jdbc.queryForObject("SELECT setval(pg_get_serial_sequence('auctions', 'id'), 100000 + "
                + "nextval(pg_get_serial_sequence('auctions', 'id')))", Long.class);
    }

    @Test
    @DisplayName("A piece in auction appears once, with the auction's id and its current price")
    void auctionedPieceCarriesTheAuctionId() throws Exception {
        moveAuctionIdsAway();
        long auction = openAuction();
        assertThat(auction).isNotEqualTo(piece);
        send(other, post("/api/v1/auctions/bids"), "{\"auctionId\":" + auction + ",\"amount\":75}")
                .andExpect(status().isCreated());

        assertThat(aboutThePiece()).singleElement().satisfies(item -> {
            assertThat(item.get("itemType").asText()).isEqualTo("auction");
            assertThat(item.get("id").asLong()).isEqualTo(auction);
            assertThat(item.get("value").decimalValue()).isEqualByComparingTo("75");
        });
    }

    @Test
    @DisplayName("A piece on sale appears once, with the piece's id and the asking price")
    void pieceOnSaleCarriesItsOwnIdAndThePrice() throws Exception {
        listAs("sale").andExpect(status().isCreated());

        assertThat(aboutThePiece()).singleElement().satisfies(item -> {
            assertThat(item.get("itemType").asText()).isEqualTo("sale");
            assertThat(item.get("id").asLong()).isEqualTo(piece);
            assertThat(item.get("value").decimalValue()).isEqualByComparingTo("350.50");
        });
    }

    @Test
    @DisplayName("A piece auctioned again shows only the running auction")
    void relistedPieceShowsOnlyTheRunningAuction() throws Exception {
        moveAuctionIdsAway();
        long first = openAuction();
        jdbc.update("UPDATE auctions SET deadline = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(60)), first);
        closer.run();
        long second = openAuction();

        assertThat(aboutThePiece()).singleElement()
                .satisfies(item -> assertThat(item.get("id").asLong()).isEqualTo(second));
    }
}
