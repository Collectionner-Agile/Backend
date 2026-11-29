package pe.collectioneer.catalog.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A published piece over the real API, and a way to make two operations on it overlap. The overlaps
 * need the row locks of a real PostgreSQL. Skipped when Docker is not available.
 */
@Testcontainers(disabledWithoutDocker = true)
// Every test creates its accounts from the same client, past the registration limit.
@SpringBootTest(properties = {"auctions.settlement.enabled=false", "auth.rate-limit.register.per-client=0"})
@AutoConfigureMockMvc
@DirtiesContext
public abstract class PieceIntegrationSupport {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
        // The schema production has, with its foreign keys: the test defaults let Hibernate invent one.
        registry.add("spring.flyway.enabled", () -> "true");
        // Needed on an empty database (see application.yml): V5 otherwise waits for Flyway itself for ever.
        registry.add("spring.flyway.postgresql.transactional-lock", () -> "false");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    protected static final String PASSWORD = "Password123!";
    private static final AtomicInteger RUNS = new AtomicInteger();

    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactions;

    protected String owner;
    protected String other;
    protected long community;
    protected long piece;
    private int run;

    @BeforeEach
    void publishAPiece() throws Exception {
        run = RUNS.incrementAndGet();
        owner = register("owner");
        other = register("visitor");
        community = body(send(owner, post("/api/v1/communities"),
                "{\"name\":\"Relojeros " + run + "\",\"description\":\"Comunidad de prueba\"}")
                .andExpect(status().isCreated())).get("id").asLong();
        piece = body(send(owner, post("/api/v1/collectibles"),
                "{\"name\":\"Old name\",\"description\":\"Old description\",\"communityId\":" + community
                        + ",\"value\":100,\"category\":\"Relojes\",\"eraYear\":1990,"
                        + "\"primaryImageUrl\":\"https://example.org/a.jpg\"}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    /** A new account for this test; returns its token. */
    protected String register(String name) throws Exception {
        String username = name + run;
        RegisterUserRequest request = new RegisterUserRequest(username, username + "@collectioneer.pe", PASSWORD, username);
        return body(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())).get("token").asText();
    }

    protected ResultActions send(String bearer, MockHttpServletRequestBuilder request, String json) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    protected ResultActions listAs(String process) throws Exception {
        return process.equals("sale")
                ? send(owner, post("/api/v1/sales"), "{\"collectibleId\":" + piece + ",\"price\":350.50}")
                : send(owner, post("/api/v1/auctions"),
                        "{\"collectibleId\":" + piece + ",\"startingPrice\":50,\"durationHours\":24}");
    }

    protected JsonNode current() throws Exception {
        return body(mockMvc.perform(get("/api/v1/collectibles/" + piece)).andExpect(status().isOk()));
    }

    protected JsonNode body(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    /** What each of two overlapping operations returned. */
    protected record Overlap<A, B>(A first, B second) { }

    /**
     * Runs {@code first} in a transaction that stays open until {@code second}, started on another
     * thread, is waiting for a database lock (or has finished); then commits it.
     */
    protected <A, B> Overlap<A, B> overlap(Callable<A> first, Callable<B> second) throws Exception {
        CountDownLatch firstDone = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            CompletableFuture<A> a = CompletableFuture.supplyAsync(() ->
                    new TransactionTemplate(transactions).execute(tx -> {
                        A result = call(first);
                        firstDone.countDown();
                        await(commit);
                        return result;
                    }), threads);
            CompletableFuture<B> b;
            try {
                await(firstDone);
                b = CompletableFuture.supplyAsync(() -> call(second), threads);
                long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
                while (!b.isDone() && !somethingWaitsForALock()) {
                    assertThat(System.nanoTime()).as("the second operation neither waited nor finished").isLessThan(deadline);
                    Thread.sleep(25);
                }
            } finally {
                commit.countDown();
            }
            return new Overlap<>(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
        }
    }

    private boolean somethingWaitsForALock() {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE wait_event_type = 'Lock')", Boolean.class));
    }

    private static <T> T call(Callable<T> operation) {
        try {
            return operation.call();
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
}
