package pe.collectioneer.catalog.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Editing a published piece. While it is on sale or in an auction it must not change under whoever
 * is buying or bidding, also when the edit and the listing arrive at the same time.
 */
class CollectibleEditIntegrationTest extends PieceIntegrationSupport {

    @Test
    @DisplayName("A free piece is edited and keeps what the request leaves out")
    void editsAFreePiece() throws Exception {
        send(other, post("/api/v1/collectibles/" + piece + "/reviews"), "{\"content\":\"Muy buena pieza\",\"rating\":3}")
                .andExpect(status().is2xxSuccessful());
        JsonNode before = current();

        edit(owner).andExpect(status().isOk());

        JsonNode after = current();
        assertThat(after.get("name").asText()).isEqualTo("New name");
        assertThat(after.get("description").asText()).isEqualTo("New description");
        assertThat(after.get("value").asDouble()).isEqualTo(640.5);
        assertThat(after.get("eraYear").isNull()).isTrue();
        for (String kept : new String[]{"primaryImageUrl", "ownerId", "rating", "reviewCount", "createdAt", "media"}) {
            assertThat(after.get(kept)).as(kept).isEqualTo(before.get(kept));
        }
        assertThat(jdbc.queryForObject("SELECT community_id FROM collectibles WHERE id = ?", Long.class, piece))
                .isEqualTo(community);
        assertThat(jdbc.queryForObject("SELECT search_text FROM collectibles WHERE id = ?", String.class, piece))
                .contains("new name").doesNotContain("old name");
    }

    @ParameterizedTest(name = "A piece in a live {0} cannot be edited")
    @ValueSource(strings = {"sale", "auction"})
    void refusesAListedPiece(String process) throws Exception {
        listAs(process).andExpect(status().isCreated());
        JsonNode before = current();

        edit(owner).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CANNOT_EDIT_PIECE_IN_PROCESS"));

        assertThat(current()).isEqualTo(before);
    }

    @Test
    @DisplayName("Cancelling the sale lets the owner edit again")
    void editableAgainAfterCancelling() throws Exception {
        long sale = body(listAs("sale").andExpect(status().isCreated())).get("id").asLong();
        send(owner, post("/api/v1/sales/" + sale + "/cancel"), "").andExpect(status().isOk());

        edit(owner).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Someone else is refused as a stranger, whether or not the piece is listed")
    void ownershipIsCheckedFirst() throws Exception {
        edit(other).andExpect(status().isForbidden());
        listAs("sale").andExpect(status().isCreated());
        edit(other).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/collectibles/" + piece).contentType(MediaType.APPLICATION_JSON).content(EDIT))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "An edit that arrives while a {0} is being opened waits and is refused")
    @ValueSource(strings = {"sale", "auction"})
    void editDuringListing(String process) throws Exception {
        var results = overlap(() -> listAs(process), () -> edit(owner));

        assertThat(results.first().andReturn().getResponse().getStatus()).isEqualTo(201);
        assertThat(results.second().andReturn().getResponse().getStatus()).isEqualTo(400);
        JsonNode after = current();
        assertThat(after.get("isLinkedToProcess").asBoolean()).isTrue();
        assertThat(after.get(process + "Id").isNull()).isFalse();
        assertThat(after.get("name").asText()).isEqualTo("Old name");
    }

    @ParameterizedTest(name = "A {0} opened while the piece is being edited keeps the edit")
    @ValueSource(strings = {"sale", "auction"})
    void listingDuringEdit(String process) throws Exception {
        var results = overlap(() -> edit(owner), () -> listAs(process));

        assertThat(results.first().andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(results.second().andReturn().getResponse().getStatus()).isEqualTo(201);
        JsonNode after = current();
        assertThat(after.get(process + "Id").isNull()).isFalse();
        assertThat(after.get("name").asText()).isEqualTo("New name");
    }

    // --- helpers ----------------------------------------------------------------------------

    private static final String EDIT = "{\"name\":\"New name\",\"description\":\"New description\",\"value\":640.5,"
            + "\"category\":\"Relojes\",\"eraYear\":null,\"primaryImageUrl\":null}";

    private ResultActions edit(String bearer) throws Exception {
        return send(bearer, put("/api/v1/collectibles/" + piece), EDIT);
    }
}
