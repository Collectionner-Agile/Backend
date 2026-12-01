package pe.collectioneer.social.interfaces.rest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.catalog.interfaces.rest.PieceIntegrationSupport;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** HU08: only members write in a community. Comments on a piece stay open to anyone signed in. */
class CommunityMembershipIntegrationTest extends PieceIntegrationSupport {

    private static final String COMMENT = "{\"body\":\"Un comentario\"}";

    private String note() {
        return "{\"communityId\":" + community + ",\"title\":\"Nota\",\"content\":\"Texto de la nota\"}";
    }

    private long foundersNote() throws Exception {
        return body(send(owner, post("/api/v1/posts"), note()).andExpect(status().isCreated())).get("id").asLong();
    }

    @Test
    @DisplayName("A non-member cannot publish a note, on either address")
    void nonMemberCannotPublish() throws Exception {
        for (String address : new String[] {"/api/v1/posts", "/new-post"}) {
            send(other, post(address), note())
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.errorCode").value("COMMUNITY_MEMBERSHIP_REQUIRED"));
        }
    }

    @Test
    @DisplayName("A non-member cannot comment on a note")
    void nonMemberCannotCommentOnANote() throws Exception {
        long note = foundersNote();

        send(other, post("/api/v1/posts/" + note + "/comments"), COMMENT)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("COMMUNITY_MEMBERSHIP_REQUIRED"));
    }

    @Test
    @DisplayName("After joining, the same person publishes and comments")
    void memberPublishesAndComments() throws Exception {
        long note = foundersNote();
        send(other, post("/api/v1/communities/" + community + "/join"), "{}").andExpect(status().is2xxSuccessful());

        send(other, post("/api/v1/posts"), note()).andExpect(status().isCreated());
        send(other, post("/api/v1/posts/" + note + "/comments"), COMMENT).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Anyone signed in may still ask about a piece")
    void commentsOnAPieceStayOpen() throws Exception {
        send(other, post("/api/v1/collectibles/" + piece + "/comments"), COMMENT).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("A comment on a note that does not exist is not stored")
    void commentOnAMissingNote() throws Exception {
        send(owner, post("/api/v1/posts/999999/comments"), COMMENT).andExpect(status().isNotFound());
    }
}
