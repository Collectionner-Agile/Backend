package pe.collectioneer.auction.infrastructure.realtime;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import pe.collectioneer.auction.domain.model.AuctionLiveEvent;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;
import pe.collectioneer.shared.domain.RateLimitExceededException;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The open Server-Sent Events connections of this instance and the auctions each one follows.
 * Each connection is written on its own background (virtual) thread, so a slow client delays
 * neither a bid nor the other clients; one that fails a write or falls too far behind is dropped
 * and reconnects.
 *
 * <p>Each stream starts with {@code ready} (the client then reloads the auction over REST, so
 * nothing between its last load and the subscription is missed), then carries {@code bid},
 * {@code closed} and {@code cancelled} events, and a comment every 25 s so proxies keep it open.
 */
@Component
public class AuctionStreamHub {

    private static final Logger log = LoggerFactory.getLogger(AuctionStreamHub.class);
    public static final int MAX_AUCTIONS_PER_STREAM = 50;
    /** Events a client may have waiting before it counts as too slow. */
    private static final int MAX_PENDING_EVENTS = 64;
    /** Retry hint for a client that already has all its streams open. */
    private static final long RETRY_AFTER_SECONDS = 30;

    private final ObjectMapper json;
    private final int maxConnections;
    private final int maxConnectionsPerClient;
    private final long timeoutMs;
    private final Map<String, Integer> byClient = new ConcurrentHashMap<>();
    private final Map<Long, Set<Subscriber>> byAuction = new ConcurrentHashMap<>();
    private final Set<Subscriber> subscribers = ConcurrentHashMap.newKeySet();
    private final ExecutorService sender = Executors.newVirtualThreadPerTaskExecutor();
    /**
     * The hub's own timer: the application's scheduled jobs share one thread, and a long one would
     * hold the heartbeats back until clients and proxies gave the streams up.
     */
    private final ScheduledExecutorService heartbeats = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("auction-stream-heartbeat").daemon().factory());
    /** Guarded by "this": once the application is stopping, no new stream is admitted. */
    private boolean stopping;

    public AuctionStreamHub(
            ObjectMapper objectMapper,
            @Value("${realtime.max-connections:1000}") int maxConnections,
            @Value("${realtime.max-connections-per-client:20}") int maxConnectionsPerClient,
            @Value("${realtime.timeout-ms:1800000}") long timeoutMs) {
        this.json = objectMapper.copy().setSerializationInclusion(JsonInclude.Include.NON_NULL);
        this.maxConnections = maxConnections;
        this.maxConnectionsPerClient = maxConnectionsPerClient;
        this.timeoutMs = timeoutMs;
    }

    /**
     * One open stream. Events wait in its own queue and a single writer sends them, so they keep
     * their order (SseEmitter is not safe for concurrent sends) and a client whose connection
     * stalls only delays itself. Nothing that queues or closes ever waits for a write.
     */
    final class Subscriber {
        private final SseEmitter emitter;
        private final Set<Long> auctionIds;
        private final String client;
        // Guarded by "this", which is never held while writing.
        private final Deque<SseEmitter.SseEventBuilder> pending = new ArrayDeque<>();
        private boolean open = true;
        private boolean writing;

        Subscriber(SseEmitter emitter, Set<Long> auctionIds, String client) {
            this.emitter = emitter;
            this.auctionIds = auctionIds;
            this.client = client;
        }

        /** Queues an event; a client too far behind is dropped (it reconnects and reloads). */
        void offer(SseEmitter.SseEventBuilder event) {
            boolean overflow;
            synchronized (this) {
                if (!open) return;
                overflow = pending.size() >= MAX_PENDING_EVENTS;
                if (!overflow) {
                    pending.add(event);
                    if (!writing) {
                        writing = true;
                        sender.execute(this::write);
                    }
                }
            }
            if (overflow) close();
        }

        private void write() {
            while (true) {
                SseEmitter.SseEventBuilder next;
                synchronized (this) {
                    next = open ? pending.poll() : null;
                    if (next == null) {
                        writing = false;
                        if (open) return;
                        break;
                    }
                }
                try {
                    emitter.send(next);
                } catch (IOException | IllegalStateException ex) {
                    // The client went away (or the response is already finished): forget it.
                    log.debug("Live stream dropped after a failed write: {}", ex.getClass().getSimpleName());
                    close();
                }
            }
            complete();
        }

        /** Forgets the client now; if a write is in progress, its writer ends the response. */
        void close() {
            boolean idle;
            synchronized (this) {
                if (!open) return;
                open = false;
                pending.clear();
                idle = !writing;
            }
            remove(this);
            if (idle) complete();
        }

        private void complete() {
            try {
                emitter.complete();
            } catch (RuntimeException ignored) {
                // Already completed by the container.
            }
        }
    }

    /**
     * Opens a stream for these auctions (1 to 50). {@code client} identifies who asks (see
     * {@link #clientKey}); each may hold a few streams so that none can take them all.
     */
    public SseEmitter subscribe(Collection<Long> auctionIds, String client) {
        Set<Long> ids = new LinkedHashSet<>(auctionIds);
        ids.remove(null);
        if (ids.isEmpty() || ids.size() > MAX_AUCTIONS_PER_STREAM) {
            throw new BusinessRuleValidationException(
                    "Sigue entre 1 y " + MAX_AUCTIONS_PER_STREAM + " subastas por conexión.", "INVALID_AUCTION_IDS");
        }
        SseEmitter emitter = newEmitter(timeoutMs);
        // Given to the emitter here, on the request's own thread, before anyone else can reach the
        // stream: it is the first event, and the emitter holds it until this thread starts the
        // response with it. Tomcat's response headers are not safe for two threads, so a write from
        // another one before that would race this thread (and the security filters) over them, and
        // the stream would die as it opened. Later writes find the response already started.
        try {
            emitter.send(SseEmitter.event().name("ready").reconnectTime(3000)
                    .data(toJson(Map.of("auctionIds", List.copyOf(ids)))));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        Subscriber subscriber = new Subscriber(emitter, Set.copyOf(ids), client);
        admit(subscriber);
        for (Long id : ids) {
            // Added inside compute: a leaving stream must not drop the set between lookup and add.
            byAuction.compute(id, (key, set) -> {
                Set<Subscriber> followers = set != null ? set : ConcurrentHashMap.newKeySet();
                followers.add(subscriber);
                return followers;
            });
        }
        emitter.onCompletion(() -> remove(subscriber));
        emitter.onTimeout(subscriber::close);
        emitter.onError(error -> remove(subscriber));
        return emitter;
    }

    /** The emitter behind a new stream; tests substitute one whose writes stall. */
    protected SseEmitter newEmitter(long timeout) {
        return new SseEmitter(timeout);
    }

    /** Counts the stream against both limits, atomically. */
    private synchronized void admit(Subscriber subscriber) {
        if (stopping) {
            throw new ServiceUnavailableException("El servidor se está reiniciando. Inténtalo en un momento.", "REALTIME_BUSY");
        }
        if (maxConnectionsPerClient > 0 && byClient.getOrDefault(subscriber.client, 0) >= maxConnectionsPerClient) {
            throw new RateLimitExceededException(
                    "Tienes demasiadas conexiones en vivo abiertas. Cierra alguna e inténtalo de nuevo.",
                    RETRY_AFTER_SECONDS);
        }
        if (subscribers.size() >= maxConnections) {
            throw new ServiceUnavailableException("Hay demasiadas conexiones en vivo. Inténtalo en un momento.", "REALTIME_BUSY");
        }
        subscribers.add(subscriber);
        byClient.merge(subscriber.client, 1, Integer::sum);
    }

    /**
     * The key a client is limited by: its IPv4 address, or the /64 network of an IPv6 one (a
     * single device or home gets a whole /64, so single addresses would limit nothing).
     */
    public static String clientKey(String remoteAddress) {
        if (remoteAddress == null) return "unknown";
        // Only literals with ':' are parsed: those never trigger a DNS lookup.
        if (remoteAddress.indexOf(':') < 0) return remoteAddress;
        try {
            byte[] address = InetAddress.getByName(remoteAddress).getAddress();
            // IPv4-mapped addresses come back as 4 bytes.
            if (address.length != 16) return InetAddress.getByAddress(address).getHostAddress();
            Arrays.fill(address, 8, 16, (byte) 0);
            return InetAddress.getByAddress(address).getHostAddress() + "/64";
        } catch (UnknownHostException ex) {
            return remoteAddress;
        }
    }

    /** Pushes the event to this instance's clients following its auction; returns how many. */
    public int deliver(AuctionLiveEvent event) {
        Set<Subscriber> targets = byAuction.get(event.auctionId());
        if (targets == null || targets.isEmpty()) return 0;
        String data = toJson(event);
        List<Subscriber> snapshot = List.copyOf(targets);
        for (Subscriber subscriber : snapshot) {
            subscriber.offer(SseEmitter.event().name(event.type()).data(data));
        }
        return snapshot.size();
    }

    @Autowired
    void startHeartbeat(@Value("${realtime.heartbeat-ms:25000}") long intervalMs) {
        heartbeats.scheduleAtFixedRate(() -> {
            try {
                heartbeat();
            } catch (RuntimeException ex) {
                // An exception would cancel every later heartbeat.
                log.warn("Live stream heartbeat failed: {}", ex.getClass().getSimpleName());
            }
        }, intervalMs, intervalMs, TimeUnit.MILLISECONDS);
    }

    public void heartbeat() {
        subscribers.forEach(subscriber -> subscriber.offer(SseEmitter.event().comment("ping")));
    }

    public int connections() {
        return subscribers.size();
    }

    private void remove(Subscriber subscriber) {
        // Several callbacks may report the same end: release the client's slot only once.
        if (subscribers.remove(subscriber)) {
            byClient.computeIfPresent(subscriber.client, (key, count) -> count > 1 ? count - 1 : null);
        }
        for (Long id : subscriber.auctionIds) {
            byAuction.computeIfPresent(id, (key, set) -> {
                set.remove(subscriber);
                return set.isEmpty() ? null : set;
            });
        }
    }

    private String toJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("live event not serialisable", ex);
        }
    }

    /** Ends this instance's streams; their clients reconnect and reload what they may have missed. */
    void disconnectAll() {
        List.copyOf(subscribers).forEach(Subscriber::close);
    }

    /**
     * Runs when the application starts to stop, before the web server waits for open requests to
     * finish: a stream never finishes by itself, so closing it any later would stall the shutdown.
     */
    @EventListener(ContextClosedEvent.class)
    void stopStreams() {
        synchronized (this) {
            stopping = true;
        }
        disconnectAll();
    }

    @PreDestroy
    void shutdown() {
        heartbeats.shutdownNow();
        stopStreams();
        sender.shutdown();
        log.debug("Live auction streams closed");
    }
}
