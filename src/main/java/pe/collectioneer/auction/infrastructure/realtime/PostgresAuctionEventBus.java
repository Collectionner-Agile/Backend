package pe.collectioneer.auction.infrastructure.realtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import pe.collectioneer.auction.domain.model.AuctionLiveEvent;
import pe.collectioneer.auction.domain.repository.AuctionEventBusPort;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Multi-instance bus over PostgreSQL LISTEN/NOTIFY: no extra infrastructure. Every instance
 * publishes with {@code pg_notify} and listens on one dedicated connection; each delivers what it
 * hears (its own events included) to its own streams.
 *
 * <p>{@code pg_notify} runs on one background thread. Callers publish from after-commit callbacks,
 * where their own connection is not yet released: taking a second one there would let a handful of
 * simultaneous bids exhaust a small pool, each waiting for another's connection.
 *
 * <p>LISTEN needs a session that stays open: on Supabase point {@code REALTIME_DATABASE_URL} at the
 * direct connection or the pooler in <em>session</em> mode (port 5432), not transaction mode
 * (6543).
 *
 * <p>A connection can die without any error (a NAT or pooler forgets it), so it is checked
 * regularly, and the listener reconnects with backoff. Events sent in the meantime are not heard:
 * once it is listening again, this instance ends its streams, and their clients reconnect and
 * reload. A notification that fails is tried again a few times and then dropped.
 */
@Component
@ConditionalOnProperty(name = "realtime.broker", havingValue = "postgres")
public class PostgresAuctionEventBus implements AuctionEventBusPort, SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(PostgresAuctionEventBus.class);
    static final String CHANNEL = "auction_events";
    /** NOTIFY payloads must stay under 8000 bytes; live events are a few hundred. */
    private static final int MAX_PAYLOAD = 7900;
    /** Events waiting to be notified; beyond this they are dropped (publishing is best effort). */
    private static final int MAX_QUEUED = 1000;
    private static final int NOTIFY_ATTEMPTS = 3;
    private static final long NOTIFY_RETRY_MS = 200;
    /** How often the listening connection must prove it is alive, and how long it has to answer. */
    private static final long CHECK_EVERY_NANOS = TimeUnit.SECONDS.toNanos(15);
    private static final int CHECK_TIMEOUT_SECONDS = 5;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate ownTransaction;
    private final AuctionStreamHub hub;
    private final ObjectMapper json;
    private final String url;
    private final String username;
    private final String password;
    private volatile boolean running;
    private volatile boolean listening;
    private Thread listener;
    private volatile ThreadPoolExecutor publisher = newPublisher();

    public PostgresAuctionEventBus(
            JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager,
            AuctionStreamHub hub,
            ObjectMapper objectMapper,
            @Value("${realtime.postgres.url:${spring.datasource.url}}") String url,
            @Value("${realtime.postgres.username:${spring.datasource.username}}") String username,
            @Value("${realtime.postgres.password:${spring.datasource.password}}") String password) {
        this.jdbc = jdbc;
        // NOTIFY is only sent on commit: give each one a transaction that does.
        this.ownTransaction = new TransactionTemplate(transactionManager);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.hub = hub;
        this.json = objectMapper;
        this.url = url;
        this.username = username;
        this.password = password;
    }

    @Override
    public void publish(AuctionLiveEvent event) {
        String payload;
        try {
            payload = json.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("live event not serialisable", ex);
        }
        if (payload.length() > MAX_PAYLOAD) {
            log.warn("Live event for auction {} too large to notify", event.auctionId());
            return;
        }
        try {
            publisher.execute(() -> send(event.auctionId(), payload));
        } catch (RejectedExecutionException ex) {
            log.warn("Live event for auction {} dropped: too many waiting or shutting down", event.auctionId());
        }
    }

    /** Retries on this same thread, so later events cannot overtake the one that failed. */
    private void send(Long auctionId, String payload) {
        for (int attempt = 1; ; attempt++) {
            try {
                ownTransaction.executeWithoutResult(status ->
                        jdbc.query("SELECT pg_notify(?, ?)", rs -> { }, CHANNEL, payload));
                return;
            } catch (RuntimeException ex) {
                if (attempt == NOTIFY_ATTEMPTS) {
                    log.warn("Live event for auction {} not notified: {}", auctionId, ex.getClass().getSimpleName());
                    return;
                }
                try {
                    Thread.sleep(NOTIFY_RETRY_MS * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    /** A single thread, so events are notified in the order they were published. */
    private static ThreadPoolExecutor newPublisher() {
        return new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(MAX_QUEUED),
                Thread.ofPlatform().name("auction-events-publisher").daemon().factory());
    }

    /** True once LISTEN is active (for health checks and tests). */
    public boolean listening() {
        return listening;
    }

    @Override
    public void start() {
        running = true;
        if (publisher.isShutdown()) publisher = newPublisher();
        listener = Thread.ofVirtual().name("auction-events-listener").start(this::listen);
    }

    @Override
    public void stop() {
        // Send what is already queued while the datasource is still there.
        publisher.shutdown();
        try {
            if (!publisher.awaitTermination(2, TimeUnit.SECONDS)) publisher.shutdownNow();
        } catch (InterruptedException ex) {
            publisher.shutdownNow();
            Thread.currentThread().interrupt();
        }
        running = false;
        listening = false;
        if (listener != null) listener.interrupt();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void listen() {
        long backoff = 1000;
        boolean missedEvents = false;
        while (running) {
            try (Connection connection = DriverManager.getConnection(url, username, password)) {
                connection.setAutoCommit(true);
                try (Statement statement = connection.createStatement()) {
                    statement.execute("LISTEN " + CHANNEL);
                }
                PGConnection pg = connection.unwrap(PGConnection.class);
                listening = true;
                backoff = 1000;
                log.info("Listening for live auction events");
                if (missedEvents) {
                    // Only now that new events are heard: clients that come back miss nothing.
                    missedEvents = false;
                    hub.disconnectAll();
                }
                long checked = System.nanoTime();
                while (running) {
                    deliverAll(pg.getNotifications(5000));
                    if (System.nanoTime() - checked < CHECK_EVERY_NANOS) continue;
                    // Waiting for notifications succeeds on a dead connection too: ask it something.
                    if (!connection.isValid(CHECK_TIMEOUT_SECONDS)) {
                        throw new SQLException("listening connection stopped answering", "08006");
                    }
                    // Those that arrived with the answer are already waiting; take them without blocking.
                    deliverAll(pg.getNotifications());
                    checked = System.nanoTime();
                }
            } catch (SQLException ex) {
                listening = false;
                missedEvents = true;
                if (!running) break;
                log.warn("Live auction listener disconnected ({}); retrying in {} ms", ex.getSQLState(), backoff);
                try {
                    Thread.sleep(backoff);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
                backoff = Math.min(30_000, backoff * 2);
            }
        }
        listening = false;
    }

    private void deliverAll(PGNotification[] notifications) {
        if (notifications == null) return;
        for (PGNotification notification : notifications) deliver(notification.getParameter());
    }

    private void deliver(String payload) {
        try {
            hub.deliver(json.readValue(payload, AuctionLiveEvent.class));
        } catch (JsonProcessingException | RuntimeException ex) {
            log.warn("Ignored an unreadable live event: {}", ex.getClass().getSimpleName());
        }
    }
}
