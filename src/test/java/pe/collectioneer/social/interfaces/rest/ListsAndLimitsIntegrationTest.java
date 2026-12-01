package pe.collectioneer.social.interfaces.rest;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Counters, limits and flags that clients show as they come. */
class ListsAndLimitsIntegrationTest extends PieceIntegrationSupport {

    @Autowired private CloseExpiredAuctionsUseCase closer;

    @Test
    @DisplayName("A location longer than the column is refused with a reason, not a server error")
    void longLocationIsRefused() throws Exception {
        send(owner, put("/api/v1/users/me"), "{\"name\":\"Ana\",\"location\":\"" + "L".repeat(101) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        send(owner, put("/api/v1/users/me"), "{\"name\":\"Ana\",\"location\":\"" + "L".repeat(100) + "\"}")
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Deleting a comment lowers the note's count")
    void deletingACommentLowersTheCount() throws Exception {
        long note = body(send(owner, post("/api/v1/posts"),
                "{\"communityId\":" + community + ",\"title\":\"Nota\",\"content\":\"Texto de la nota\"}")
                .andExpect(status().isCreated())).get("id").asLong();
        send(other, post("/api/v1/communities/" + community + "/join"), "{}").andExpect(status().is2xxSuccessful());
        long first = comment(note, "Primero");
        comment(note, "Segundo");
        assertThat(commentCount(note)).isEqualTo(2);

        send(other, delete("/api/v1/comments/" + first), "").andExpect(status().isNoContent());

        assertThat(commentCount(note)).isEqualTo(1);
    }

    private long comment(long note, String text) throws Exception {
        return body(send(other, post("/api/v1/posts/" + note + "/comments"), "{\"body\":\"" + text + "\"}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private int commentCount(long note) throws Exception {
        return body(mockMvc.perform(get("/api/v1/posts/" + note)).andExpect(status().isOk())).get("commentsCount").asInt();
    }

    private List<JsonNode> auctionItems() throws Exception {
        List<JsonNode> found = new ArrayList<>();
        body(mockMvc.perform(get("/api/v1/communities/" + community + "/feed")).andExpect(status().isOk()))
                .forEach(item -> {
                    if (item.get("itemType").asText().equals("auction")) found.add(item);
                });
        return found;
    }

    @Test
    @DisplayName("A community feed says whether each auction still takes bids")
    void feedSaysWhetherAnAuctionIsOpen() throws Exception {
        long auction = body(listAs("auction").andExpect(status().isCreated())).get("id").asLong();
        assertThat(auctionItems()).singleElement()
                .satisfies(item -> assertThat(item.path("auctionOpen").asBoolean(false)).isTrue());

        jdbc.update("UPDATE auctions SET deadline = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(60)), auction);
        closer.run();

        assertThat(auctionItems()).singleElement().satisfies(item -> {
            assertThat(item.hasNonNull("auctionOpen")).isTrue();
            assertThat(item.get("auctionOpen").asBoolean()).isFalse();
        });
    }

    @Test
    @DisplayName("Active sales can be read page by page")
    void salesArePaged() throws Exception {
        jdbc.update("UPDATE sales SET status = 'CANCELLED' WHERE status = 'ACTIVE'");
        listAs("sale").andExpect(status().isCreated());
        long second = body(send(owner, post("/api/v1/collectibles"),
                "{\"name\":\"Segunda\",\"description\":\"x\",\"communityId\":" + community + ",\"value\":5,\"category\":\"Relojes\"}")
                .andExpect(status().isCreated())).get("id").asLong();
        send(owner, post("/api/v1/sales"), "{\"collectibleId\":" + second + ",\"price\":10}")
                .andExpect(status().isCreated());

        assertThat(piecesOnPage(0)).containsExactly(second);
        assertThat(piecesOnPage(1)).containsExactly(piece);
        assertThat(piecesOnPage(2)).isEmpty();
        mockMvc.perform(get("/api/v1/sales?page=-1")).andExpect(status().isBadRequest());
    }

    private List<Long> piecesOnPage(int page) throws Exception {
        List<Long> pieces = new ArrayList<>();
        body(mockMvc.perform(get("/api/v1/sales?limit=1&page=" + page)).andExpect(status().isOk()))
                .forEach(sale -> pieces.add(sale.get("collectibleId").asLong()));
        return pieces;
    }
}
