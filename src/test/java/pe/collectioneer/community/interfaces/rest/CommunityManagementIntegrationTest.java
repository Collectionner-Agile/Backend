package pe.collectioneer.community.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.catalog.interfaces.rest.PieceIntegrationSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What the app needs to let a founder manage a community. */
class CommunityManagementIntegrationTest extends PieceIntegrationSupport {

    private JsonNode community(String bearer) throws Exception {
        return body(send(bearer, get("/api/v1/communities/" + community), "").andExpect(status().isOk()));
    }

    private long userId(String bearer) throws Exception {
        return body(send(bearer, get("/api/v1/auth/me"), "").andExpect(status().isOk())).get("id").asLong();
    }

    @Test
    @DisplayName("Every community answer names its founder")
    void namesTheFounder() throws Exception {
        long founder = userId(owner);

        assertThat(community(other).get("founderId").asLong()).isEqualTo(founder);
        assertThat(body(mockMvc.perform(get("/api/v1/communities/" + community))).get("founderId").asLong())
                .isEqualTo(founder);
        JsonNode edited = body(send(owner, put("/api/v1/communities/" + community),
                "{\"name\":\"Relojeros de Lima\",\"description\":\"Nueva descripción\"}").andExpect(status().isOk()));
        assertThat(edited.get("founderId").asLong()).isEqualTo(founder);
        assertThat(edited.get("memberCount").asInt()).isPositive();
    }

    @Test
    @DisplayName("A community with auctions cannot be deleted, and the answer says why")
    void keepsACommunityWithAuctions() throws Exception {
        listAs("auction").andExpect(status().isCreated());

        send(owner, delete("/api/v1/communities/" + community), "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("COMMUNITY_HAS_AUCTIONS"));

        community(owner);
    }

    @Test
    @DisplayName("Without auctions the founder deletes it; its notes go and its pieces stay")
    void deletesACommunity() throws Exception {
        long note = body(send(owner, post("/api/v1/posts"),
                "{\"communityId\":" + community + ",\"title\":\"Nota\",\"content\":\"Contenido de la nota\"}")
                .andExpect(status().isCreated())).get("id").asLong();
        send(other, delete("/api/v1/communities/" + community), "").andExpect(status().isForbidden());

        send(owner, delete("/api/v1/communities/" + community), "").andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/communities/" + community)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/posts/" + note)).andExpect(status().isNotFound());
        current();
    }
}
