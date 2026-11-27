package pe.collectioneer.notification.application.usecase;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.notification.domain.model.Notification;
import pe.collectioneer.notification.domain.repository.NotificationRepositoryPort;
import pe.collectioneer.shared.domain.AuctionClosed;
import pe.collectioneer.social.domain.repository.UserListRepositoryPort;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/** The background writer: callers never wait for it, order is kept, a failure stops nothing. */
class NotificationProducerTest {

    private final NotificationRepositoryPort repository = mock(NotificationRepositoryPort.class);
    private final NotificationProducer producer = new NotificationProducer(repository,
            mock(CollectibleRepositoryPort.class), mock(UserRepositoryPort.class), mock(UserListRepositoryPort.class));
    private final List<Long> written = new CopyOnWriteArrayList<>();
    private final CountDownLatch database = new CountDownLatch(1);

    @AfterEach
    void tearDown() {
        database.countDown();
        producer.shutdown();
    }

    /** Auction {@code id} ends without bids: one notification, for the seller. */
    private static AuctionClosed unsold(long id) {
        return new AuctionClosed(id, 1L, 10L, null, null, Set.of(), Instant.now());
    }

    /** Writes wait for {@link #database}; the one for {@code failing} then throws. */
    private void slowDatabase(long failing) {
        doAnswer(call -> {
            assertThat(database.await(5, TimeUnit.SECONDS)).isTrue();
            List<Notification> batch = call.getArgument(0);
            long auction = batch.get(0).targetId();
            if (auction == failing) throw new IllegalStateException("database down");
            written.add(auction);
            return null;
        }).when(repository).saveAll(anyList());
    }

    @Test
    @DisplayName("The caller does not wait for the write; batches keep their order and a failed one stops nothing")
    void orderedAndIsolated() throws Exception {
        slowDatabase(2);

        for (long id = 1; id <= 20; id++) producer.onAuctionClosed(unsold(id));

        assertThat(written).isEmpty();
        assertThat(producer.awaitPending(Duration.ofMillis(100))).isFalse();
        database.countDown();
        assertThat(producer.awaitPending(Duration.ofSeconds(5))).isTrue();
        assertThat(written).containsExactly(1L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L,
                11L, 12L, 13L, 14L, 15L, 16L, 17L, 18L, 19L, 20L);
    }

    @Test
    @DisplayName("Shutting down writes what is queued; later events are refused without failing the caller")
    void shutdownDrains() {
        slowDatabase(-1);
        for (long id = 1; id <= 3; id++) producer.onAuctionClosed(unsold(id));

        database.countDown();
        producer.shutdown();
        producer.onAuctionClosed(unsold(4));

        assertThat(written).containsExactly(1L, 2L, 3L);
    }
}
