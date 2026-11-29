package pe.collectioneer.catalog.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Editing a published piece. While it is on sale or in an auction it must not change under whoever
 * is buying or bidding, also when the edit and the listing arrive at the same time. The concurrent
 * cases need the row locks of a real PostgreSQL. Skipped when Docker is not available.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "auctions.settlement.enabled=false")
@AutoConfigureMockMvc
@DirtiesContext
class CollectibleEditIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
    }

    private static final AtomicInteger USERS = new AtomicInteger();

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactions;

    private String owner;
    private String other;
    private long community;
    private long piece;

    @BeforeEach
    void setUp() throws Exception {
        int run = USERS.incrementAndGet();
        owner = register("editor" + run);
        other = register("visitor" + run);
        community = body(send(owner, post("/api/v1/communities"),
                "{\"name\":\"Relojeros " + run + "\",\"description\":\"Comunidad de prueba\"}")
                .andExpect(status().isCreated())).get("id").asLong();
        piece = body(send(owner, post("/api/v1/collectibles"),
                "{\"name\":\"Old name\",\"description\":\"Old description\",\"communityId\":" + community
                        + ",\"value\":100,\"category\":\"Relojes\",\"eraYear\":1990,"
                        + "\"primaryImageUrl\":\"https://example.org/a.jpg\"}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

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
        MvcResult[] results = overlap(() -> listAs(process), () -> edit(owner));

        assertThat(results[0].getResponse().getStatus()).isEqualTo(201);
        assertThat(results[1].getResponse().getStatus()).isEqualTo(400);
        JsonNode after = current();
        assertThat(after.get("isLinkedToProcess").asBoolean()).isTrue();
        assertThat(after.get(process + "Id").isNull()).isFalse();
        assertThat(after.get("name").asText()).isEqualTo("Old name");
    }

    @ParameterizedTest(name = "A {0} opened while the piece is being edited keeps the edit")
    @ValueSource(strings = {"sale", "auction"})
    void listingDuringEdit(String process) throws Exception {
        MvcResult[] results = overlap(() -> edit(owner), () -> listAs(process));

        assertThat(results[0].getResponse().getStatus()).isEqualTo(200);
        assertThat(results[1].getResponse().getStatus()).isEqualTo(201);
        JsonNode after = current();
        assertThat(after.get(process + "Id").isNull()).isFalse();
        assertThat(after.get("name").asText()).isEqualTo("New name");
    }

    // --- helpers ----------------------------------------------------------------------------

    private static final String EDIT = "{\"name\":\"New name\",\"description\":\"New description\",\"value\":640.5,"
            + "\"category\":\"Relojes\",\"eraYear\":null,\"primaryImageUrl\":null}";

    @FunctionalInterface
    private interface Request {
        ResultActions run() throws Exception;
    }

    /**
     * Runs {@code first} in a transaction that stays open until {@code second}, sent from another
     * thread, is waiting for a database lock (or has answered); then commits it.
     */
    private MvcResult[] overlap(Request first, Request second) throws Exception {
        CountDownLatch firstDone = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            CompletableFuture<MvcResult> a = CompletableFuture.supplyAsync(() ->
                    new TransactionTemplate(transactions).execute(tx -> {
                        MvcResult result = result(first);
                        firstDone.countDown();
                        await(commit);
                        return result;
                    }), threads);
            await(firstDone);
            CompletableFuture<MvcResult> b = CompletableFuture.supplyAsync(() -> result(second), threads);
            try {
                long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
                while (!b.isDone() && !somethingWaitsForALock()) {
                    assertThat(System.nanoTime()).as("the second request neither waited nor answered").isLessThan(deadline);
                    Thread.sleep(25);
                }
            } finally {
                commit.countDown();
            }
            return new MvcResult[]{a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS)};
        }
    }

    private boolean somethingWaitsForALock() {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE wait_event_type = 'Lock')", Boolean.class));
    }

    private static MvcResult result(Request request) {
        try {
            return request.run().andReturn();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(30, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    private String register(String username) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(username, username + "@collectioneer.pe", "Password123!", username);
        return body(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())).get("token").asText();
    }

    private ResultActions send(String bearer, MockHttpServletRequestBuilder request, String json) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions edit(String bearer) throws Exception {
        return send(bearer, put("/api/v1/collectibles/" + piece), EDIT);
    }

    private ResultActions listAs(String process) throws Exception {
        return process.equals("sale")
                ? send(owner, post("/api/v1/sales"), "{\"collectibleId\":" + piece + ",\"price\":350.50}")
                : send(owner, post("/api/v1/auctions"),
                        "{\"collectibleId\":" + piece + ",\"startingPrice\":50,\"durationHours\":24}");
    }

    private JsonNode current() throws Exception {
        return body(mockMvc.perform(get("/api/v1/collectibles/" + piece)).andExpect(status().isOk()));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
