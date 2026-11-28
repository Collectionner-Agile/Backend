package pe.collectioneer.auction.infrastructure.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import pe.collectioneer.auction.domain.model.AuctionLiveEvent;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/** What happens to the live streams when the database connection misbehaves. Needs Docker. */
@Testcontainers(disabledWithoutDocker = true)
class PostgresAuctionEventBusRecoveryTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    /** A hub with real streams that also records the events it was asked to push. */
    static class RecordingHub extends AuctionStreamHub {
        final List<Long> delivered = new CopyOnWriteArrayList<>();

        RecordingHub() {
            super(Jackson2ObjectMapperBuilder.json().build(), 10, 10, 60_000);
        }

        @Override
        public int deliver(AuctionLiveEvent event) {
            delivered.add(event.auctionId());
            return super.deliver(event);
        }

        @Override
        protected SseEmitter newEmitter(long timeout) {
            return new SseEmitter(timeout) {
                @Override
                public void send(SseEventBuilder builder) {
                }
            };
        }
    }

    /**
     * Forwards bytes to PostgreSQL. {@link #forgetOpenConnections} does what a NAT or a pooler
     * that drops an idle session does: the sockets stay open and nothing gets through any more.
     */
    static class Proxy implements AutoCloseable {
        private final ServerSocket server = new ServerSocket(0);
        private final List<AtomicBoolean> forgotten = new CopyOnWriteArrayList<>();
        private final List<Socket> sockets = new CopyOnWriteArrayList<>();

        Proxy() throws IOException {
            Thread.ofVirtual().start(() -> {
                try {
                    while (true) {
                        Socket client = server.accept();
                        Socket target = new Socket(POSTGRES.getHost(), POSTGRES.getMappedPort(5432));
                        sockets.add(client);
                        sockets.add(target);
                        AtomicBoolean dead = new AtomicBoolean();
                        forgotten.add(dead);
                        pipe(client.getInputStream(), target.getOutputStream(), dead);
                        pipe(target.getInputStream(), client.getOutputStream(), dead);
                    }
                } catch (IOException closed) {
                    // the test is over
                }
            });
        }

        private static void pipe(InputStream in, OutputStream out, AtomicBoolean dead) {
            Thread.ofVirtual().start(() -> {
                byte[] buffer = new byte[4096];
                try {
                    for (int n; (n = in.read(buffer)) >= 0; ) {
                        if (dead.get()) continue;
                        out.write(buffer, 0, n);
                        out.flush();
                    }
                } catch (IOException closed) {
                    // one side went away
                }
            });
        }

        String url() {
            return "jdbc:postgresql://localhost:" + server.getLocalPort() + "/" + POSTGRES.getDatabaseName();
        }

        void forgetOpenConnections() {
            forgotten.forEach(dead -> dead.set(true));
        }

        @Override
        public void close() throws IOException {
            server.close();
            for (Socket socket : sockets) socket.close();
        }
    }

    private final ObjectMapper json = Jackson2ObjectMapperBuilder.json().build();
    private final RecordingHub hub = new RecordingHub();
    private final List<PostgresAuctionEventBus> buses = new ArrayList<>();

    @AfterEach
    void stop() {
        buses.forEach(PostgresAuctionEventBus::stop);
        hub.shutdown();
    }

    private static DriverManagerDataSource direct() {
        return new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private PostgresAuctionEventBus listeningBus(DriverManagerDataSource publishing, String listenUrl)
            throws InterruptedException {
        PostgresAuctionEventBus bus = new PostgresAuctionEventBus(new JdbcTemplate(publishing),
                new DataSourceTransactionManager(publishing), hub, json, listenUrl, POSTGRES.getUsername(),
                POSTGRES.getPassword());
        buses.add(bus);
        bus.start();
        await(Duration.ofSeconds(10), bus::listening);
        assertThat(bus.listening()).isTrue();
        return bus;
    }

    private static void await(Duration timeout, BooleanSupplier condition) throws InterruptedException {
        Instant limit = Instant.now().plus(timeout);
        while (!condition.getAsBoolean() && Instant.now().isBefore(limit)) Thread.sleep(50);
    }

    @Test
    @DisplayName("A LISTEN connection that dies without a word is noticed and replaced")
    void silentlyDeadConnection() throws Exception {
        try (Proxy proxy = new Proxy()) {
            PostgresAuctionEventBus bus = listeningBus(direct(), proxy.url());
            bus.publish(AuctionLiveEvent.cancelled(1L));
            await(Duration.ofSeconds(10), () -> hub.delivered.contains(1L));
            assertThat(hub.delivered).containsExactly(1L);

            proxy.forgetOpenConnections();

            Instant limit = Instant.now().plusSeconds(45);
            while (!hub.delivered.contains(2L) && Instant.now().isBefore(limit)) {
                bus.publish(AuctionLiveEvent.cancelled(2L));
                Thread.sleep(1_000);
            }
            assertThat(hub.delivered).as("events heard again after the cut").contains(2L);
        }
    }

    @Test
    @DisplayName("After losing the LISTEN connection, open streams are ended so their clients reload")
    void reconnectionEndsStreams() throws Exception {
        PostgresAuctionEventBus bus = listeningBus(direct(), POSTGRES.getJdbcUrl() + "&ApplicationName=live-listener");
        hub.subscribe(Set.of(1L), "watcher");
        Thread.sleep(500);
        assertThat(hub.connections()).as("the first connection ends nothing").isEqualTo(1);

        Integer ended = new JdbcTemplate(direct()).queryForObject("SELECT count(*) FILTER (WHERE pg_terminate_backend(pid)) "
                + "FROM pg_stat_activity WHERE application_name = 'live-listener'", Integer.class);
        assertThat(ended).isEqualTo(1);

        await(Duration.ofSeconds(10), () -> hub.connections() == 0);
        assertThat(hub.connections()).isZero();
        // By the time clients come back, events reach them again.
        assertThat(bus.listening()).isTrue();
    }

    @Test
    @DisplayName("A notification that fails once is sent again")
    void failedNotifyIsRetried() throws Exception {
        AtomicInteger failures = new AtomicInteger();
        DriverManagerDataSource flaky = new DriverManagerDataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()) {
            @Override
            public Connection getConnection() throws SQLException {
                if (failures.getAndDecrement() > 0) throw new SQLException("database briefly unreachable", "08001");
                return super.getConnection();
            }
        };
        PostgresAuctionEventBus bus = listeningBus(flaky, POSTGRES.getJdbcUrl());

        failures.set(1);
        bus.publish(AuctionLiveEvent.cancelled(5L));
        bus.publish(AuctionLiveEvent.cancelled(6L));

        await(Duration.ofSeconds(10), () -> hub.delivered.size() >= 2);
        assertThat(hub.delivered).containsExactly(5L, 6L);
    }
}
