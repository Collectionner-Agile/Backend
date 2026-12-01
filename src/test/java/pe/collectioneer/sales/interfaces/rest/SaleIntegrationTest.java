package pe.collectioneer.sales.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;
import pe.collectioneer.notification.application.usecase.NotificationProducer;
import pe.collectioneer.sales.domain.model.Sale;
import pe.collectioneer.sales.domain.repository.SaleRepositoryPort;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** HU05: buying and selling a piece at a fixed price, through the API. */
@SpringBootTest(properties = "auctions.settlement.enabled=false")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class SaleIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private SaleRepositoryPort saleRepository;
    @Autowired private NotificationProducer producer;

    private String seller;
    private String buyer;
    private String other;
    private long sellerId;
    private long buyerId;

    @BeforeEach
    void setUp() throws Exception {
        seller = register("seller");
        buyer = register("buyer");
        other = register("other");
        sellerId = me(seller);
        buyerId = me(buyer);
    }

    // --- helpers ----------------------------------------------------------------------------

    private String register(String username) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(username, username + "@collectioneer.pe", "Password123!", username);
        String body = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("token").asText();
    }

    private long me(String bearer) throws Exception {
        return json(mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private JsonNode json(String body) throws Exception {
        return objectMapper.readTree(body);
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json(result.andReturn().getResponse().getContentAsString());
    }

    private long piece(String name) throws Exception {
        return body(mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"description\":\"x\",\"communityId\":1,\"value\":100,\"category\":\"Relojes\"}"))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private ResultActions listForSale(String bearer, long piece, String price) throws Exception {
        return mockMvc.perform(post("/api/v1/sales")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"collectibleId\":" + piece + ",\"price\":" + price + "}"));
    }

    private long sale(long piece) throws Exception {
        return body(listForSale(seller, piece, "350.50").andExpect(status().isCreated())).get("id").asLong();
    }

    private ResultActions act(String bearer, long sale, String action) throws Exception {
        return mockMvc.perform(post("/api/v1/sales/" + sale + "/" + action).header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer));
    }

    private JsonNode collectible(long piece) throws Exception {
        return body(mockMvc.perform(get("/api/v1/collectibles/" + piece)).andExpect(status().isOk()));
    }

    private JsonNode notifications(String bearer) throws Exception {
        // Written in the background, after the request answers.
        assertThat(producer.awaitPending(Duration.ofSeconds(10))).isTrue();
        return body(mockMvc.perform(get("/api/v1/users/me/notifications").header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer))
                .andExpect(status().isOk())).get("items");
    }

    // --- HU05 -------------------------------------------------------------------------------

    @Test
    @DisplayName("HU05-E1: buying an active sale reserves the piece; both sides see the operation")
    void purchaseActiveSale() throws Exception {
        long piece = piece("Omega Speedmaster 1969");
        long sale = sale(piece);

        assertThat(collectible(piece).get("saleId").asLong()).isEqualTo(sale);
        mockMvc.perform(get("/api/v1/sales")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(sale))
                .andExpect(jsonPath("$[0].status").value("active"))
                .andExpect(jsonPath("$[0].collectibleName").value("Omega Speedmaster 1969"));

        act(buyer, sale, "purchase").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("reserved"))
                .andExpect(jsonPath("$.buyerId").value(buyerId))
                .andExpect(jsonPath("$.buyerName").value("buyer"))
                .andExpect(jsonPath("$.price").value(350.50));

        mockMvc.perform(get("/api/v1/sales/mine").param("role", "buyer").header(HttpHeaders.AUTHORIZATION, "Bearer " + buyer))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(sale));
        mockMvc.perform(get("/api/v1/sales/mine").param("role", "seller").header(HttpHeaders.AUTHORIZATION, "Bearer " + seller))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("reserved"));
        mockMvc.perform(get("/api/v1/sales/mine")).andExpect(status().isUnauthorized());

        // The piece stays with the seller and blocked until the operation is closed.
        JsonNode reservedPiece = collectible(piece);
        assertThat(reservedPiece.get("ownerId").asLong()).isEqualTo(sellerId);
        assertThat(reservedPiece.get("isLinkedToProcess").asBoolean()).isTrue();

        JsonNode sellerNotes = notifications(seller);
        assertThat(sellerNotes.get(0).get("type").asText()).isEqualTo("SALE_PURCHASED");
        assertThat(sellerNotes.get(0).get("targetType").asText()).isEqualTo("sale");
        assertThat(sellerNotes.get(0).get("targetId").asLong()).isEqualTo(sale);
    }

    @Test
    @DisplayName("HU05-E2: a piece already reserved or withdrawn cannot be bought")
    void notAvailable() throws Exception {
        long sale = sale(piece("Game Boy DMG"));
        act(buyer, sale, "purchase").andExpect(status().isOk());
        act(other, sale, "purchase").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SALE_NOT_AVAILABLE"));

        long withdrawn = sale(piece("Lego 10179"));
        act(seller, withdrawn, "cancel").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("cancelled"));
        act(buyer, withdrawn, "purchase").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SALE_NOT_AVAILABLE"));

        act(buyer, 999_999, "purchase").andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("HU05-E3: the seller cannot buy their own piece")
    void ownPiece() throws Exception {
        long sale = sale(piece("Charizard 1st edition"));
        act(seller, sale, "purchase").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SELF_PURCHASE_FORBIDDEN"));
        mockMvc.perform(get("/api/v1/sales/" + sale)).andExpect(jsonPath("$.status").value("active"));
    }

    @Test
    @DisplayName("Buying needs a session")
    void anonymousCannotBuy() throws Exception {
        long sale = sale(piece("Seiko 6139"));
        mockMvc.perform(post("/api/v1/sales/" + sale + "/purchase")).andExpect(status().isUnauthorized());
    }

    // --- listing rules ----------------------------------------------------------------------

    @Test
    @DisplayName("Only the owner lists a piece, once, and not while it is in an auction")
    void listingRules() throws Exception {
        long piece = piece("Nintendo 64");
        listForSale(buyer, piece, "100").andExpect(status().isForbidden());
        listForSale(seller, piece, "0").andExpect(status().isBadRequest());

        sale(piece);
        listForSale(seller, piece, "120").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("ALREADY_IN_PROCESS"));
        mockMvc.perform(post("/api/v1/auctions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"collectibleId\":" + piece + ",\"startingPrice\":100,\"durationHours\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("ALREADY_IN_PROCESS"));

        long auctioned = piece("Rolex 1675");
        mockMvc.perform(post("/api/v1/auctions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"collectibleId\":" + auctioned + ",\"startingPrice\":100,\"durationHours\":1}"))
                .andExpect(status().isCreated());
        listForSale(seller, auctioned, "500").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("ALREADY_IN_PROCESS"));
    }

    // --- closing the operation (INC-05) -----------------------------------------------------

    @Test
    @DisplayName("With delivery and receipt confirmed the sale completes and the piece changes hands")
    void completeOperation() throws Exception {
        long piece = piece("Casio F-91W prototipo");
        long sale = sale(piece);
        act(buyer, sale, "purchase").andExpect(status().isOk());

        act(buyer, sale, "confirm-delivery").andExpect(status().isForbidden());
        act(seller, sale, "confirm-delivery").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("reserved"))
                .andExpect(jsonPath("$.sellerConfirmed").value(true))
                .andExpect(jsonPath("$.buyerConfirmed").value(false));
        assertThat(notifications(buyer).get(0).get("type").asText()).isEqualTo("SALE_DELIVERED");

        // Once a confirmation exists the operation can no longer be called off.
        act(buyer, sale, "cancel").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SALE_CONFIRMATION_STARTED"));

        act(buyer, sale, "confirm-receipt").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("completed"))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());

        JsonNode sold = collectible(piece);
        assertThat(sold.get("ownerId").asLong()).isEqualTo(buyerId);
        assertThat(sold.get("isLinkedToProcess").asBoolean()).isFalse();
        assertThat(sold.get("saleId").isNull()).isTrue();
        assertThat(notifications(seller).get(0).get("type").asText()).isEqualTo("SALE_COMPLETED");
        assertThat(notifications(buyer).get(0).get("type").asText()).isEqualTo("SALE_COMPLETED");

        act(buyer, sale, "confirm-receipt").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("SALE_NOT_RESERVED"));

        // The new owner can sell it on.
        mockMvc.perform(post("/api/v1/sales")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + buyer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"collectibleId\":" + piece + ",\"price\":400}"))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Calling off a reservation frees the piece and tells the other side")
    void cancelReservation() throws Exception {
        long piece = piece("Polaroid SX-70");
        long sale = sale(piece);
        act(buyer, sale, "purchase").andExpect(status().isOk());
        act(other, sale, "cancel").andExpect(status().isForbidden());
        act(buyer, sale, "cancel").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("cancelled"));

        JsonNode freed = collectible(piece);
        assertThat(freed.get("isLinkedToProcess").asBoolean()).isFalse();
        assertThat(freed.get("ownerId").asLong()).isEqualTo(sellerId);
        assertThat(notifications(seller).get(0).get("type").asText()).isEqualTo("SALE_CANCELLED");
        sale(piece); // relisting works
    }

    @Test
    @DisplayName("Two purchases of the same sale at once: only the first one to commit wins")
    void concurrentPurchase() {
        Sale listed = saleRepository.save(Sale.list(insertPiece(), sellerId, java.math.BigDecimal.TEN, Instant.now()));
        Sale first = saleRepository.findById(listed.getId()).orElseThrow();
        Sale second = saleRepository.findById(listed.getId()).orElseThrow();

        first.purchase(buyerId, Instant.now());
        saleRepository.save(first);

        long otherId = jdbc.queryForObject("SELECT id FROM users WHERE username = 'other'", Long.class);
        second.purchase(otherId, Instant.now()); // still looks active in this stale copy
        assertThatThrownBy(() -> saleRepository.save(second)).isInstanceOf(ObjectOptimisticLockingFailureException.class);
        assertThat(saleRepository.findById(listed.getId()).orElseThrow().getBuyerId()).isEqualTo(buyerId);
    }

    @Test
    @DisplayName("Deleting an account cancels its open reservations and frees the pieces")
    void accountDeletion() throws Exception {
        long piece = piece("Walkman TPS-L2");
        long sale = sale(piece);
        act(other, sale, "purchase").andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/delete-account")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Password123!\"}"))
                .andExpect(status().is2xxSuccessful());

        mockMvc.perform(get("/api/v1/sales/" + sale)).andExpect(jsonPath("$.status").value("cancelled"));
        assertThat(collectible(piece).get("isLinkedToProcess").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("When the buyer deletes their account, the seller is told the reservation fell through")
    void buyerAccountDeletionTellsTheSeller() throws Exception {
        long piece = piece("Game Boy Light");
        long sale = sale(piece);
        act(buyer, sale, "purchase").andExpect(status().isOk());

        deleteAccount(buyer);

        JsonNode latest = notifications(seller).get(0);
        assertThat(latest.get("type").asText()).isEqualTo("SALE_CANCELLED");
        assertThat(latest.get("body").asText()).contains("eliminó su cuenta", "vuelve a estar disponible");
    }

    @Test
    @DisplayName("When the seller deletes their account, the buyer is told the purchase was called off")
    void sellerAccountDeletionTellsTheBuyer() throws Exception {
        long piece = piece("Minidisc MZ-R30");
        long sale = sale(piece);
        act(buyer, sale, "purchase").andExpect(status().isOk());

        deleteAccount(seller);

        JsonNode latest = notifications(buyer).get(0);
        assertThat(latest.get("type").asText()).isEqualTo("SALE_CANCELLED");
        assertThat(latest.get("title").asText()).contains("Minidisc MZ-R30");
        assertThat(latest.get("body").asText()).contains("Quien vende eliminó su cuenta");
    }

    @Test
    @DisplayName("Deleting an account with a listing nobody reserved tells nobody")
    void accountDeletionWithAnUnreservedListingTellsNobody() throws Exception {
        sale(piece("Discman D-50"));

        deleteAccount(seller);

        assertThat(notifications(buyer)).isEmpty();
        assertThat(notifications(other)).isEmpty();
    }

    private void deleteAccount(String bearer) throws Exception {
        mockMvc.perform(post("/api/v1/auth/delete-account")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Password123!\"}"))
                .andExpect(status().is2xxSuccessful());
    }

    private long insertPiece() {
        try {
            return piece("Pieza directa " + System.nanoTime());
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
