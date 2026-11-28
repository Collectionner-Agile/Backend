package pe.collectioneer.auction.infrastructure.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import pe.collectioneer.auction.domain.model.AuctionLiveEvent;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two "instances" (two buses with their own hubs) on one PostgreSQL: an event published by one
 * reaches the clients of both. Skipped when Docker is not available.
 */
@Testcontainers(disabledWithoutDocker = true)
class PostgresAuctionEventBusTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    /** A hub that records what it would push to its clients. */
    static class RecordingHub extends AuctionStreamHub {
        final List<AuctionLiveEvent> delivered = new CopyOnWriteArrayList<>();

        RecordingHub(ObjectMapper json) {
            super(json, 10, 10, 60_000);
        }

        @Override
        public int deliver(AuctionLiveEvent event) {
            delivered.add(event);
            return 1;
        }
    }

    private final ObjectMapper json = Jackson2ObjectMapperBuilder.json().build();
    private final List<PostgresAuctionEventBus> buses = new ArrayList<>();

    private PostgresAuctionEventBus instance(RecordingHub hub) {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword());
        PostgresAuctionEventBus bus = new PostgresAuctionEventBus(new JdbcTemplate(dataSource),
                new DataSourceTransactionManager(dataSource), hub, json, POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword());
        bus.start();
        buses.add(bus);
        return bus;
    }

    @AfterEach
    void stop() {
        buses.forEach(PostgresAuctionEventBus::stop);
    }

    private static void await(java.util.function.BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 200 && !condition.getAsBoolean(); i++) Thread.sleep(25);
    }

    @Test
    @DisplayName("An event published on one instance reaches the streams of every instance, intact")
    void fansOutAcrossInstances() throws Exception {
        RecordingHub hubA = new RecordingHub(json);
        RecordingHub hubB = new RecordingHub(json);
        PostgresAuctionEventBus a = instance(hubA);
        PostgresAuctionEventBus b = instance(hubB);
        await(() -> a.listening() && b.listening());
        assertThat(a.listening()).isTrue();
        assertThat(b.listening()).isTrue();

        Instant at = Instant.parse("2026-11-25T15:00:00Z");
        a.publish(AuctionLiveEvent.bid(12L, new BigDecimal("250.50"), 4, "carol", at, at.plusSeconds(3600)));
        b.publish(AuctionLiveEvent.closed(13L, false, null, null, at));
        await(() -> hubA.delivered.size() == 2 && hubB.delivered.size() == 2);

        for (RecordingHub hub : List.of(hubA, hubB)) {
            assertThat(hub.delivered).extracting(AuctionLiveEvent::type).containsExactlyInAnyOrder("bid", "closed");
            AuctionLiveEvent bid = hub.delivered.stream().filter(e -> e.type().equals("bid")).findFirst().orElseThrow();
            assertThat(bid.amount()).isEqualByComparingTo("250.50");
            assertThat(bid.bidderName()).isEqualTo("carol");
            assertThat(bid.at()).isEqualTo(at);
        }
    }

    @Test
    @DisplayName("Publishing still works when called after another transaction has committed")
    void ownTransaction() throws Exception {
        RecordingHub hub = new RecordingHub(json);
        PostgresAuctionEventBus bus = instance(hub);
        await(bus::listening);
        bus.publish(AuctionLiveEvent.cancelled(99L));
        await(() -> !hub.delivered.isEmpty());
        assertThat(hub.delivered).singleElement().extracting(AuctionLiveEvent::auctionId).isEqualTo(99L);
    }

    @Test
    @DisplayName("Publishing right after a commit needs no second connection while the first is still held")
    void doesNotNeedASecondConnection() throws Exception {
        RecordingHub hub = new RecordingHub(json);
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(POSTGRES.getJdbcUrl());
        config.setUsername(POSTGRES.getUsername());
        config.setPassword(POSTGRES.getPassword());
        // Every connection busy committing a bid: here, the only one.
        config.setMaximumPoolSize(1);
        config.setConnectionTimeout(3_000);
        try (HikariDataSource pool = new HikariDataSource(config)) {
            DataSourceTransactionManager transactions = new DataSourceTransactionManager(pool);
            PostgresAuctionEventBus bus = new PostgresAuctionEventBus(new JdbcTemplate(pool), transactions, hub, json,
                    POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
            buses.add(bus);
            bus.start();
            await(bus::listening);

            // As AuctionLiveEvents does it: from an after-commit callback, connection not yet released.
            new TransactionTemplate(transactions).executeWithoutResult(status ->
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            bus.publish(AuctionLiveEvent.cancelled(7L));
                        }
                    }));

            await(() -> !hub.delivered.isEmpty());
            assertThat(hub.delivered).singleElement().extracting(AuctionLiveEvent::auctionId).isEqualTo(7L);
            bus.stop();
        }
    }

    @Test
    @DisplayName("Events published one after another arrive in that order")
    void keepsOrder() throws Exception {
        RecordingHub hub = new RecordingHub(json);
        PostgresAuctionEventBus bus = instance(hub);
        await(bus::listening);

        for (long id = 1; id <= 50; id++) bus.publish(AuctionLiveEvent.cancelled(id));

        await(() -> hub.delivered.size() == 50);
        assertThat(hub.delivered).extracting(AuctionLiveEvent::auctionId)
                .containsExactlyElementsOf(java.util.stream.LongStream.rangeClosed(1, 50).boxed().toList());
    }
}
