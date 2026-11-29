package pe.collectioneer.catalog.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import pe.collectioneer.auction.application.usecase.SettleAuctionUseCase;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Reviews, photos, deletion, sales and auctions all change the same stored piece. When two of them
 * overlap, neither may undo what the other did.
 */
class PieceConcurrentWritesIntegrationTest extends PieceIntegrationSupport {

    private static final String PNG = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhWMjWgAAAABJRU5ErkJggg==";

    @Autowired private SettleAuctionUseCase settleAuction;

    @Test
    @DisplayName("A review sent while a sale is being opened does not undo the sale")
    void reviewDuringListing() throws Exception {
        both(() -> listAs("sale"), 201, () -> review(other, 3), 201);

        assertListed("saleId");
        assertRating(1, 3.0);
    }

    @Test
    @DisplayName("A sale opened while a review is being saved keeps the review")
    void listingDuringReview() throws Exception {
        both(() -> review(other, 3), 201, () -> listAs("sale"), 201);

        assertListed("saleId");
        assertRating(1, 3.0);
    }

    @Test
    @DisplayName("Two reviews sent at once are both counted")
    void twoReviewsAtOnce() throws Exception {
        String third = register("third");

        both(() -> review(other, 3), 201, () -> review(third, 5), 201);

        assertRating(2, 4.0);
    }

    @Test
    @DisplayName("A sale opened while a review is being deleted keeps both changes")
    void listingDuringReviewRemoval() throws Exception {
        long review = body(review(other, 3).andExpect(status().isCreated())).get("id").asLong();

        both(() -> send(other, delete("/api/v1/reviews/" + review), ""), 204, () -> listAs("sale"), 201);

        assertListed("saleId");
        assertThat(current().get("reviewCount").asInt()).isZero();
    }

    @Test
    @DisplayName("A sale opened while a photo is being added keeps the photo")
    void listingDuringUpload() throws Exception {
        both(() -> upload(), 201, () -> listAs("sale"), 201);

        assertListed("saleId");
        assertThat(current().get("media")).hasSize(1);
    }

    @Test
    @DisplayName("A photo added while the sale completes does not give the piece back to the seller")
    void uploadDuringCompletion() throws Exception {
        String buyer = register("buyer");
        long sale = reservedSale(buyer);
        send(owner, post("/api/v1/sales/" + sale + "/confirm-delivery"), "").andExpect(status().isOk());

        both(() -> upload(), 201, () -> send(buyer, post("/api/v1/sales/" + sale + "/confirm-receipt"), ""), 200);

        assertThat(current().get("ownerId").asLong()).isEqualTo(userId(buyer));
        assertFree();
    }

    @Test
    @DisplayName("A review sent while a sale is cancelled does not leave the piece locked")
    void cancelDuringReview() throws Exception {
        long sale = body(listAs("sale").andExpect(status().isCreated())).get("id").asLong();

        both(() -> review(other, 3), 201, () -> send(owner, post("/api/v1/sales/" + sale + "/cancel"), ""), 200);

        assertFree();
        assertRating(1, 3.0);
    }

    @Test
    @DisplayName("A review sent while an auction is cancelled does not leave the piece locked")
    void auctionCancelDuringReview() throws Exception {
        long auction = body(listAs("auction").andExpect(status().isCreated())).get("id").asLong();

        both(() -> review(other, 3), 201, () -> send(owner, delete("/api/v1/auctions/" + auction), ""), 204);

        assertFree();
        assertRating(1, 3.0);
    }

    @Test
    @DisplayName("A review sent while an unsold auction closes does not leave the piece locked")
    void settlementDuringReview() throws Exception {
        long auction = body(listAs("auction").andExpect(status().isCreated())).get("id").asLong();
        Instant afterTheDeadline = Instant.now().plus(Duration.ofDays(2));

        var results = overlap(() -> review(other, 3), () -> settleAuction.settle(auction, afterTheDeadline));

        results.first().andExpect(status().isCreated());
        assertThat(results.second()).isPresent();
        assertFree();
        assertRating(1, 3.0);
    }

    @Test
    @DisplayName("Deleting the buyer's account while a review is saved frees the reserved piece")
    void accountDeletionDuringReview() throws Exception {
        String buyer = register("buyer");
        reservedSale(buyer);

        both(() -> review(other, 3), 201,
                () -> send(buyer, post("/api/v1/auth/delete-account"), "{\"currentPassword\":\"" + PASSWORD + "\"}"), 204);

        assertFree();
        assertRating(1, 3.0);
    }

    @Test
    @DisplayName("A piece cannot be deleted while a sale of it is being opened")
    void deleteDuringListing() throws Exception {
        both(() -> listAs("sale"), 201, () -> send(owner, delete("/api/v1/collectibles/" + piece), ""), 400);

        assertListed("saleId");
    }

    // --- helpers ----------------------------------------------------------------------------

    /** Overlaps two requests and checks that each was answered as if it had run alone, in turn. */
    private void both(Callable<ResultActions> first, int firstStatus, Callable<ResultActions> second, int secondStatus)
            throws Exception {
        var results = overlap(first, second);
        assertThat(results.first().andReturn().getResponse().getStatus()).as("first").isEqualTo(firstStatus);
        assertThat(results.second().andReturn().getResponse().getStatus()).as("second").isEqualTo(secondStatus);
    }

    private ResultActions review(String bearer, int rating) throws Exception {
        return send(bearer, post("/api/v1/collectibles/" + piece + "/reviews"),
                "{\"content\":\"Muy buena pieza\",\"rating\":" + rating + "}");
    }

    private ResultActions upload() throws Exception {
        return send(owner, post("/api/v1/media/upload"), "{\"mediaName\":\"foto.png\",\"content\":\"" + PNG
                + "\",\"contentType\":\"image/png\",\"attachedToId\":" + piece + "}");
    }

    private long reservedSale(String buyer) throws Exception {
        long sale = body(listAs("sale").andExpect(status().isCreated())).get("id").asLong();
        send(buyer, post("/api/v1/sales/" + sale + "/purchase"), "").andExpect(status().isOk());
        return sale;
    }

    private long userId(String bearer) throws Exception {
        return body(send(bearer, get("/api/v1/auth/me"), "").andExpect(status().isOk())).get("id").asLong();
    }

    private void assertListed(String id) throws Exception {
        JsonNode now = current();
        assertThat(now.get("isLinkedToProcess").asBoolean()).as("linked").isTrue();
        assertThat(now.get(id).isNull()).as(id + " is missing").isFalse();
    }

    private void assertFree() throws Exception {
        JsonNode now = current();
        assertThat(now.get("isLinkedToProcess").asBoolean()).as("linked").isFalse();
        assertThat(now.get("saleId").isNull()).as("saleId").isTrue();
        assertThat(now.get("auctionId").isNull()).as("auctionId").isTrue();
    }

    private void assertRating(int count, double average) throws Exception {
        JsonNode now = current();
        assertThat(now.get("reviewCount").asInt()).as("reviewCount").isEqualTo(count);
        assertThat(now.get("rating").asDouble()).as("rating").isEqualTo(average);
    }
}
