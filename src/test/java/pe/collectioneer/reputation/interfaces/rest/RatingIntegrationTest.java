package pe.collectioneer.reputation.interfaces.rest;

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
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** HU09: rating the counterpart of a finished operation, on the real schema. */
class RatingIntegrationTest extends PieceIntegrationSupport {

    @Autowired private NotificationProducer producer;

    private long ownerId;
    private long otherId;

    @BeforeEach
    void ids() throws Exception {
        ownerId = userId(owner);
        otherId = userId(other);
    }

    // --- HU09 scenario 1: rating after a completed operation --------------------------------

    @Test
    @DisplayName("HU09-E1: after a completed sale each side rates the other, and the profile shows it")
    void ratingAfterACompletedSale() throws Exception {
        long sale = completedSale(other);

        eligibility(other, "sale", sale).andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.reason").value((Object) null))
                .andExpect(jsonPath("$.counterpartId").value(ownerId))
                .andExpect(jsonPath("$.counterpartName").value(username(owner)))
                .andExpect(jsonPath("$.rating").value((Object) null));

        JsonNode rating = body(rate(other, "sale", sale, 5, "Todo perfecto").andExpect(status().isCreated())
                .andExpect(jsonPath("$.operationType").value("sale"))
                .andExpect(jsonPath("$.operationId").value(sale))
                .andExpect(jsonPath("$.score").value(5))
                .andExpect(jsonPath("$.comment").value("Todo perfecto"))
                .andExpect(jsonPath("$.raterId").value(otherId))
                .andExpect(jsonPath("$.raterName").value(username(other)))
                .andExpect(jsonPath("$.ratedId").value(ownerId)));
        assertThat(Duration.between(Instant.parse(rating.get("createdAt").asText()),
                Instant.parse(rating.get("editableUntil").asText()))).isEqualTo(Duration.ofDays(7));
        assertThat(rating.get("updatedAt").asText()).isNotBlank();

        mockMvc.perform(get("/api/v1/users/" + ownerId + "/reputation")).andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(ownerId))
                .andExpect(jsonPath("$.average").value(5.0))
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.ratings[0].id").value(rating.get("id").asLong()))
                .andExpect(jsonPath("$.ratings[0].comment").value("Todo perfecto"));

        // The seller rates the buyer for the same operation.
        eligibility(owner, "sale", sale).andExpect(jsonPath("$.eligible").value(true))
                .andExpect(jsonPath("$.counterpartId").value(otherId));
        rate(owner, "sale", sale, 4, null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.ratedId").value(otherId))
                .andExpect(jsonPath("$.comment").value((Object) null));

        assertThat(ratingNotices(owner, ownerId)).isEqualTo(1);
        assertThat(ratingNotices(other, otherId)).isEqualTo(1);
    }

    @Test
    @DisplayName("HU09-E1: an accepted exchange lets both sides rate each other")
    void ratingAfterAnAcceptedExchange() throws Exception {
        long exchange = exchange(piece);
        send(other, post("/api/v1/exchanges/" + exchange + "/accept"), "").andExpect(status().isOk());

        rate(owner, "exchange", exchange, 3, "Bien").andExpect(status().isCreated())
                .andExpect(jsonPath("$.operationType").value("exchange"))
                .andExpect(jsonPath("$.ratedId").value(otherId));
        rate(other, "exchange", exchange, 5, null).andExpect(status().isCreated())
                .andExpect(jsonPath("$.ratedId").value(ownerId));
    }

    @Test
    @DisplayName("HU09-E3: a sale and an exchange with the same number are different operations")
    void operationsAreKeptApart() throws Exception {
        // Both tables hand out the same number next.
        jdbc.queryForObject("SELECT setval('sales_id_seq', 5000)", Long.class);
        jdbc.queryForObject("SELECT setval('exchanges_id_seq', 5000)", Long.class);
        long sold = publish(owner);
        long sale = body(sendSale(owner, sold)).get("id").asLong();
        complete(sale, other);
        long exchange = exchange(piece);
        send(other, post("/api/v1/exchanges/" + exchange + "/accept"), "").andExpect(status().isOk());
        assertThat(exchange).isEqualTo(sale);

        rate(other, "sale", sale, 5, null).andExpect(status().isCreated());

        eligibility(other, "exchange", exchange).andExpect(jsonPath("$.eligible").value(true));
        rate(other, "exchange", exchange, 4, null).andExpect(status().isCreated());
        assertThat(count()).isEqualTo(2);
    }

    @Test
    @DisplayName("HU09-E1: the average is given with one decimal over every rating received")
    void averageWithOneDecimal() throws Exception {
        receivedRatings(ownerId, 5, 4, 4);

        mockMvc.perform(get("/api/v1/users/" + ownerId + "/reputation")).andExpect(status().isOk())
                .andExpect(jsonPath("$.average").value(4.3))
                .andExpect(jsonPath("$.count").value(3));
    }

    @Test
    @DisplayName("HU09-E1: the profile lists the 20 newest ratings but counts them all")
    void atMostTwentyNewestFirst() throws Exception {
        int[] scores = new int[25];
        java.util.Arrays.fill(scores, 2);
        scores[0] = 5;  // the oldest, out of the list but inside the average
        receivedRatings(ownerId, scores);

        JsonNode reputation = body(mockMvc.perform(get("/api/v1/users/" + ownerId + "/reputation"))
                .andExpect(status().isOk()));

        assertThat(reputation.get("count").asInt()).isEqualTo(25);
        assertThat(reputation.get("average").asDouble()).isEqualTo(2.1);
        assertThat(reputation.get("ratings")).hasSize(20);
        assertThat(reputation.get("ratings").get(0).get("operationId").asLong()).isEqualTo(1024);
        assertThat(reputation.get("ratings").get(19).get("operationId").asLong()).isEqualTo(1005);
    }

    @Test
    @DisplayName("HU09: someone without ratings has no average; an unknown person is not found")
    void emptyReputation() throws Exception {
        mockMvc.perform(get("/api/v1/users/" + ownerId + "/reputation")).andExpect(status().isOk())
                .andExpect(jsonPath("$.average").value((Object) null))
                .andExpect(jsonPath("$.count").value(0))
                .andExpect(jsonPath("$.ratings").isEmpty());
        mockMvc.perform(get("/api/v1/users/999999/reputation")).andExpect(status().isNotFound());
    }

    // --- HU09 scenario 2: blocked without an eligible operation -----------------------------

    @Test
    @DisplayName("HU09-E2: a sale that is not completed cannot be rated")
    void saleNotCompleted() throws Exception {
        long sale = body(listAs("sale").andExpect(status().isCreated())).get("id").asLong();
        // Active: nobody bought it yet.
        assertNotEligible(owner, "sale", sale);
        send(other, post("/api/v1/sales/" + sale + "/purchase"), "").andExpect(status().isOk());
        assertNotEligible(owner, "sale", sale);
        assertNotEligible(other, "sale", sale);
        send(owner, post("/api/v1/sales/" + sale + "/confirm-delivery"), "").andExpect(status().isOk());
        assertNotEligible(other, "sale", sale);
        assertThat(count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"pending", "reject", "cancel"})
    @DisplayName("HU09-E2: an exchange that was not accepted cannot be rated")
    void exchangeNotAccepted(String end) throws Exception {
        long exchange = exchange(piece);
        if (!end.equals("pending")) {
            send(end.equals("reject") ? other : owner, post("/api/v1/exchanges/" + exchange + "/" + end), "")
                    .andExpect(status().isOk());
        }

        assertNotEligible(owner, "exchange", exchange);
        assertNotEligible(other, "exchange", exchange);
        assertThat(count()).isZero();
    }

    @Test
    @DisplayName("HU09-E2: someone outside the operation cannot rate it nor look into it")
    void outsiders() throws Exception {
        String third = register("third");
        long sale = completedSale(other);
        long exchange = exchange(publish(owner));
        send(other, post("/api/v1/exchanges/" + exchange + "/accept"), "").andExpect(status().isOk());
        // Not finished either: the answer must still not say how it stands.
        long thirdsSale = body(sendSale(third, publish(third))).get("id").asLong();

        assertOutsider(third, "sale", sale);
        assertOutsider(third, "exchange", exchange);
        assertOutsider(owner, "sale", thirdsSale);
        assertThat(count()).isZero();
    }

    @Test
    @DisplayName("HU09-E2: operations that do not exist, bad types, scores and comments are refused")
    void badRequests() throws Exception {
        long sale = completedSale(other);

        eligibility(other, "sale", 999999).andExpect(status().isNotFound());
        rate(other, "exchange", 999999, 5, null).andExpect(status().isNotFound());
        eligibility(other, "auction", sale).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_OPERATION_TYPE"));
        rate(other, "auction", sale, 5, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_OPERATION_TYPE"));
        for (String score : new String[]{"0", "6", "null"}) {
            send(other, post("/api/v1/ratings"), "{\"operationType\":\"sale\",\"operationId\":" + sale
                    + ",\"score\":" + score + "}").andExpect(status().isBadRequest());
        }
        rate(other, "sale", sale, 5, "x".repeat(501)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        assertThat(count()).isZero();
        rate(other, "sale", sale, 1, "x".repeat(500)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("HU09: rating and eligibility need a session; the reputation does not")
    void sessions() throws Exception {
        mockMvc.perform(get("/api/v1/ratings/eligibility?operationType=sale&operationId=1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/ratings").contentType("application/json")
                        .content("{\"operationType\":\"sale\",\"operationId\":1,\"score\":5}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/ratings/1").contentType("application/json").content("{\"score\":5}"))
                .andExpect(status().isUnauthorized());
    }

    // --- HU09 scenario 3: duplicate rating --------------------------------------------------

    @Test
    @DisplayName("HU09-E3: a second rating of the same operation is refused and the first one stays")
    void duplicateRating() throws Exception {
        long sale = completedSale(other);
        long rating = body(rate(other, "sale", sale, 5, "Primera").andExpect(status().isCreated())).get("id").asLong();

        rate(other, "sale", sale, 1, "Segunda").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("RATING_DUPLICATE"));

        eligibility(other, "sale", sale).andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.reason").value("RATING_DUPLICATE"))
                .andExpect(jsonPath("$.rating.id").value(rating))
                .andExpect(jsonPath("$.rating.comment").value("Primera"));
        mockMvc.perform(get("/api/v1/users/" + ownerId + "/reputation"))
                .andExpect(jsonPath("$.count").value(1)).andExpect(jsonPath("$.average").value(5.0));
        assertThat(ratingNotices(owner, ownerId)).isEqualTo(1);
    }

    @Test
    @DisplayName("HU09-E3: two copies of the same rating sent at once leave one")
    void duplicateAtOnce() throws Exception {
        long sale = completedSale(other);

        var results = overlap(() -> rate(other, "sale", sale, 5, null), () -> rate(other, "sale", sale, 4, null));

        results.first().andExpect(status().isCreated());
        results.second().andExpect(status().isConflict()).andExpect(jsonPath("$.errorCode").value("RATING_DUPLICATE"));
        assertThat(count()).isEqualTo(1);
    }

    // --- HU09 editing -----------------------------------------------------------------------

    @Test
    @DisplayName("HU09: the author edits the rating within 7 days; nobody else can")
    void editWithinTheWindow() throws Exception {
        long sale = completedSale(other);
        long rating = body(rate(other, "sale", sale, 5, "Primera").andExpect(status().isCreated())).get("id").asLong();
        age(rating, Duration.ofDays(7).minusMinutes(5));

        send(other, put("/api/v1/ratings/" + rating), "{\"score\":2,\"comment\":\"Corregida\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(rating))
                .andExpect(jsonPath("$.score").value(2))
                .andExpect(jsonPath("$.comment").value("Corregida"));
        mockMvc.perform(get("/api/v1/users/" + ownerId + "/reputation")).andExpect(jsonPath("$.average").value(2.0));

        send(owner, put("/api/v1/ratings/" + rating), "{\"score\":5}").andExpect(status().isForbidden());
        send(other, put("/api/v1/ratings/" + rating), "{\"score\":9}").andExpect(status().isBadRequest());
        send(other, put("/api/v1/ratings/999999"), "{\"score\":5}").andExpect(status().isNotFound());
        assertThat(ratingNotices(owner, ownerId)).isEqualTo(1);
    }

    @Test
    @DisplayName("HU09: after 7 days the rating can no longer be edited")
    void editAfterTheWindow() throws Exception {
        long sale = completedSale(other);
        long rating = body(rate(other, "sale", sale, 5, "Primera").andExpect(status().isCreated())).get("id").asLong();
        age(rating, Duration.ofDays(7).plusMinutes(1));

        send(other, put("/api/v1/ratings/" + rating), "{\"score\":1}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("RATING_EDIT_WINDOW_CLOSED"));

        eligibility(other, "sale", sale).andExpect(jsonPath("$.rating.score").value(5));
        JsonNode stored = body(eligibility(other, "sale", sale)).get("rating");
        assertThat(Instant.parse(stored.get("editableUntil").asText()))
                .isCloseTo(Instant.now(), within(2, ChronoUnit.MINUTES));
    }

    // --- HU09 account deletion --------------------------------------------------------------

    @Test
    @DisplayName("HU09: a deleted account keeps the ratings it gave, under the anonymised name")
    void ratingsOutliveTheirAuthor() throws Exception {
        long sale = completedSale(other);
        rate(other, "sale", sale, 4, "Buen trato").andExpect(status().isCreated());

        send(other, post("/api/v1/auth/delete-account"), "{\"currentPassword\":\"" + PASSWORD + "\"}")
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/users/" + ownerId + "/reputation")).andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.ratings[0].comment").value("Buen trato"))
                .andExpect(jsonPath("$.ratings[0].raterName")
                        .value(org.hamcrest.Matchers.startsWith("cuenta_eliminada_")));
    }

    // --- helpers ----------------------------------------------------------------------------

    /** {@code owner} sells {@code piece} to {@code buyer} and both confirm. */
    private long completedSale(String buyer) throws Exception {
        long sale = body(listAs("sale").andExpect(status().isCreated())).get("id").asLong();
        complete(sale, buyer);
        return sale;
    }

    private void complete(long sale, String buyer) throws Exception {
        send(buyer, post("/api/v1/sales/" + sale + "/purchase"), "").andExpect(status().isOk());
        send(owner, post("/api/v1/sales/" + sale + "/confirm-delivery"), "").andExpect(status().isOk());
        send(buyer, post("/api/v1/sales/" + sale + "/confirm-receipt"), "").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("completed"));
    }

    private void assertOutsider(String bearer, String type, long operation) throws Exception {
        eligibility(bearer, type, operation).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("RATING_NOT_PARTICIPANT"));
        rate(bearer, type, operation, 5, null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("RATING_NOT_PARTICIPANT"));
    }

    private ResultActions sendSale(String seller, long of) throws Exception {
        return send(seller, post("/api/v1/sales"), "{\"collectibleId\":" + of + ",\"price\":10}")
                .andExpect(status().isCreated());
    }

    private long publish(String bearer) throws Exception {
        return body(send(bearer, post("/api/v1/collectibles"),
                "{\"name\":\"Another piece\",\"description\":\"x\",\"communityId\":" + community + ",\"value\":50}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    /** {@code owner} offers one of its pieces for a new piece of {@code other}. */
    private long exchange(long offered) throws Exception {
        return body(send(owner, post("/api/v1/exchanges"), "{\"offeredCollectibleId\":" + offered
                + ",\"requestedCollectibleId\":" + publish(other) + "}").andExpect(status().isCreated()))
                .get("id").asLong();
    }

    private ResultActions eligibility(String bearer, String type, long operation) throws Exception {
        return send(bearer, get("/api/v1/ratings/eligibility?operationType=" + type + "&operationId=" + operation), "");
    }

    private ResultActions rate(String bearer, String type, long operation, int score, String comment) throws Exception {
        String text = comment == null ? "" : ",\"comment\":\"" + comment + "\"";
        return send(bearer, post("/api/v1/ratings"), "{\"operationType\":\"" + type + "\",\"operationId\":" + operation
                + ",\"score\":" + score + text + "}");
    }

    private void assertNotEligible(String bearer, String type, long operation) throws Exception {
        eligibility(bearer, type, operation).andExpect(status().isOk())
                .andExpect(jsonPath("$.eligible").value(false))
                .andExpect(jsonPath("$.reason").value("RATING_NOT_ELIGIBLE"))
                .andExpect(jsonPath("$.rating").value((Object) null));
        rate(bearer, type, operation, 5, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("RATING_NOT_ELIGIBLE"));
    }

    /** Ratings straight into the table, oldest first, for operations 1000, 1001, ... */
    private void receivedRatings(long rated, int... scores) throws Exception {
        Instant start = Instant.now().minus(Duration.ofDays(60));
        for (int i = 0; i < scores.length; i++) {
            java.sql.Timestamp at = java.sql.Timestamp.from(start.plus(Duration.ofHours(i)));
            jdbc.update("INSERT INTO ratings (operation_type, operation_id, rater_id, rated_id, score, created_at, "
                    + "updated_at) VALUES ('SALE', ?, ?, ?, ?, ?, ?)", 1000 + i, otherId, rated, scores[i], at, at);
        }
    }

    private void age(long rating, Duration age) {
        jdbc.update("UPDATE ratings SET created_at = ? WHERE id = ?",
                java.sql.Timestamp.from(Instant.now().minus(age)), rating);
    }

    private int count() {
        // Only this test's people: the database is shared by the tests of the class.
        return jdbc.queryForObject("SELECT COUNT(*) FROM ratings WHERE rated_id IN (?, ?) OR rater_id IN (?, ?)",
                Integer.class, ownerId, otherId, ownerId, otherId);
    }

    private long ratingNotices(String bearer, long ratedId) throws Exception {
        assertThat(producer.awaitPending(Duration.ofSeconds(10))).isTrue();
        long found = 0;
        for (JsonNode n : body(send(bearer, get("/api/v1/users/me/notifications?size=50"), "")
                .andExpect(status().isOk())).get("items")) {
            if (n.get("type").asText().equals("RATING_RECEIVED") && n.get("targetType").asText().equals("profile")
                    && n.get("targetId").asLong() == ratedId) {
                found++;
            }
        }
        return found;
    }

    private long userId(String bearer) throws Exception {
        return body(send(bearer, get("/api/v1/auth/me"), "").andExpect(status().isOk())).get("id").asLong();
    }

    private String username(String bearer) throws Exception {
        return body(send(bearer, get("/api/v1/auth/me"), "").andExpect(status().isOk())).get("username").asText();
    }
}
