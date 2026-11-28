package pe.collectioneer.auction.infrastructure.realtime;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import pe.collectioneer.auction.domain.model.AuctionLiveEvent;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/** One client whose connection stops accepting writes must not hold back anyone else. */
class AuctionStreamHubSlowClientTest {

    /** Records what is written to it. A stalling one blocks on every write after the first. */
    static class FakeEmitter extends SseEmitter {
        final List<String> written = new CopyOnWriteArrayList<>();
        final CountDownLatch release = new CountDownLatch(1);
        volatile boolean completed;
        private final boolean stalls;

        FakeEmitter(boolean stalls) {
            super(60_000L);
            this.stalls = stalls;
        }

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            if (stalls && !written.isEmpty()) {
                try {
                    release.await();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IOException(ex);
                }
            }
            StringBuilder text = new StringBuilder();
            builder.build().forEach(part -> text.append(part.getData()));
            written.add(text.toString());
        }

        @Override
        public void complete() {
            completed = true;
        }
    }

    private final Deque<FakeEmitter> nextEmitters = new ArrayDeque<>();
    private final AuctionStreamHub hub = new AuctionStreamHub(Jackson2ObjectMapperBuilder.json().build(), 100, 0, 60_000) {
        @Override
        protected SseEmitter newEmitter(long timeout) {
            return nextEmitters.removeFirst();
        }
    };
    private final List<FakeEmitter> opened = new CopyOnWriteArrayList<>();

    private FakeEmitter open(boolean stalls) {
        FakeEmitter emitter = new FakeEmitter(stalls);
        nextEmitters.add(emitter);
        opened.add(emitter);
        hub.subscribe(Set.of(1L), "client-" + opened.size());
        return emitter;
    }

    @AfterEach
    void releaseStalled() {
        opened.forEach(emitter -> emitter.release.countDown());
        hub.shutdown();
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 200 && !condition.getAsBoolean(); i++) Thread.sleep(10);
    }

    @Test
    @DisplayName("The others keep receiving events and heartbeats while one client is stuck")
    void othersAreNotHeldBack() throws Exception {
        // Several stuck ones, so the healthy client cannot come first in every iteration by luck.
        for (int i = 0; i < 8; i++) open(true);
        FakeEmitter healthy = open(false);
        await(() -> !healthy.written.isEmpty());

        hub.deliver(AuctionLiveEvent.cancelled(1L));
        hub.heartbeat();

        await(() -> healthy.written.size() == 3);
        assertThat(healthy.written).hasSize(3);
        assertThat(healthy.written.get(0)).contains("event:ready");
        assertThat(String.join("", healthy.written)).contains("event:cancelled").contains(":ping");
    }

    @Test
    @DisplayName("Events reach each client in the order they were delivered")
    void keepsOrder() throws Exception {
        FakeEmitter client = open(false);

        for (int i = 1; i <= 50; i++) {
            hub.deliver(AuctionLiveEvent.bid(1L, java.math.BigDecimal.valueOf(i), i, "bob", null, null));
        }

        await(() -> client.written.size() == 51);
        assertThat(client.written).hasSize(51);
        for (int i = 1; i <= 50; i++) {
            assertThat(client.written.get(i)).contains("\"bidCount\":" + i + ",");
        }
    }

    @Test
    @DisplayName("A client that falls too far behind is dropped, without ever blocking the sender")
    void dropsTheHopeless() throws Exception {
        FakeEmitter stuck = open(true);
        await(() -> !stuck.written.isEmpty());

        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            for (int i = 0; i < 200; i++) hub.deliver(AuctionLiveEvent.cancelled(1L));
        });

        assertThat(hub.connections()).isZero();
        // Once its blocked write returns, the stream is closed and nothing queued is replayed.
        stuck.release.countDown();
        await(() -> stuck.completed);
        assertThat(stuck.completed).isTrue();
        assertThat(stuck.written).hasSizeLessThanOrEqualTo(2);
    }
}
