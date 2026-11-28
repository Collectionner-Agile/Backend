package pe.collectioneer.auction.infrastructure.realtime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import pe.collectioneer.auction.domain.model.AuctionLiveEvent;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

class AuctionStreamHubConcurrencyTest {

    /** Keeps the callback the servlet container would run when the response ends. */
    static class ClosableEmitter extends SseEmitter {
        Runnable ended;

        @Override
        public void send(SseEventBuilder builder) {
        }

        @Override
        public synchronized void onCompletion(Runnable callback) {
            ended = callback;
        }
    }

    /**
     * Tomcat's response headers are not safe for two threads. Until the request's own thread has
     * started the response, a write from another thread races it (and the security filters) over
     * them: the stream dies as it opens, or the request hangs. An event handed to the emitter
     * before subscribe returns is written out by the request thread when it starts the response.
     */
    @Test
    @DisplayName("The first event is given to the emitter by the request's own thread, before subscribe returns")
    void readyIsHandedOverByTheRequestThread() {
        List<Thread> firstSenders = new CopyOnWriteArrayList<>();
        AuctionStreamHub hub = new AuctionStreamHub(Jackson2ObjectMapperBuilder.json().build(), 1000, 0, 60_000) {
            @Override
            protected SseEmitter newEmitter(long timeout) {
                return new SseEmitter(timeout) {
                    @Override
                    public void send(SseEventBuilder builder) {
                        firstSenders.add(Thread.currentThread());
                    }
                };
            }
        };
        try {
            for (int i = 0; i < 200; i++) {
                firstSenders.clear();
                hub.subscribe(Set.of(1L), "client-" + i);
                assertThat(firstSenders).as("stream %d, as subscribe returns", i)
                        .containsExactly(Thread.currentThread());
            }
        } finally {
            hub.shutdown();
        }
    }

    @Test
    @DisplayName("A stream opened while the only other watcher leaves still receives the auction's events")
    void subscribingWhileTheLastWatcherLeaves() throws Exception {
        ThreadLocal<ClosableEmitter> created = new ThreadLocal<>();
        AuctionStreamHub hub = new AuctionStreamHub(Jackson2ObjectMapperBuilder.json().build(), 100, 0, 60_000) {
            @Override
            protected SseEmitter newEmitter(long timeout) {
                ClosableEmitter emitter = new ClosableEmitter();
                created.set(emitter);
                return emitter;
            }
        };
        ExecutorService threads = Executors.newFixedThreadPool(2);
        // The overlap is a narrow window: many rounds make it certain to be hit.
        int rounds = 50_000;
        int deaf = 0;
        try {
            for (int i = 0; i < rounds; i++) {
                ClosableEmitter old = (ClosableEmitter) hub.subscribe(Set.of(1L), "old");
                CyclicBarrier together = new CyclicBarrier(2);
                Future<?> leaving = threads.submit(() -> {
                    together.await();
                    old.ended.run();
                    return null;
                });
                Future<ClosableEmitter> arriving = threads.submit(() -> {
                    together.await();
                    return (ClosableEmitter) hub.subscribe(Set.of(1L), "new");
                });
                leaving.get();
                ClosableEmitter fresh = arriving.get();
                if (hub.deliver(AuctionLiveEvent.cancelled(1L)) != 1) deaf++;
                fresh.ended.run();
            }
        } finally {
            threads.shutdownNow();
            hub.shutdown();
        }
        assertThat(deaf).as("streams left without events, of %d rounds", rounds).isZero();
    }
}
