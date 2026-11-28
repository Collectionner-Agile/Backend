package pe.collectioneer.identity.interfaces.rest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.shared.domain.RateLimitExceededException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthRateLimiterTest {

    private final MovableClock clock = new MovableClock();

    /** Two of each, so that every limit is reached quickly. */
    private final AuthRateLimiter limiter = new AuthRateLimiter(2, 2, 2, 2, 2, 2, 2, clock);

    @Test
    @DisplayName("A try becomes free again when it leaves the window, and the refusal says when")
    void triesLeaveTheWindow() {
        limiter.resetPassword("client");
        clock.advance(Duration.ofMinutes(5));
        limiter.resetPassword("client");

        assertThatThrownBy(() -> limiter.resetPassword("client"))
                .isInstanceOfSatisfying(RateLimitExceededException.class,
                        refused -> assertThat(refused.getRetryAfterSeconds()).isEqualTo(600));

        clock.advance(Duration.ofMinutes(10).plusSeconds(1));
        assertThatCode(() -> limiter.resetPassword("client")).doesNotThrowAnyException();
        assertThatThrownBy(() -> limiter.resetPassword("client")).isInstanceOf(RateLimitExceededException.class);
    }

    @Test
    @DisplayName("Refused tries do not push the end of the block further away")
    void refusedTriesDoNotExtendTheBlock() {
        limiter.register("client");
        limiter.register("client");
        for (int i = 0; i < 20; i++) {
            clock.advance(Duration.ofMinutes(2));
            assertThatThrownBy(() -> limiter.register("client")).isInstanceOf(RateLimitExceededException.class);
        }

        clock.advance(Duration.ofMinutes(21));
        assertThatCode(() -> limiter.register("client")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Passwords sent all at once get no more tries than passwords sent one by one")
    void aBurstGetsNoExtraTries() throws Exception {
        AuthRateLimiter strict = new AuthRateLimiter(10, 10, 10, 0, 0, 0, 0, clock);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(32);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                results.add(threads.submit(() -> {
                    start.await();
                    try {
                        strict.login("client", "account");
                        return true;
                    } catch (RateLimitExceededException refused) {
                        return false;
                    }
                }));
            }
            start.countDown();
            int allowed = 0;
            for (Future<Boolean> result : results) {
                if (result.get(10, TimeUnit.SECONDS)) allowed++;
            }
            assertThat(allowed).isEqualTo(10);
        } finally {
            threads.shutdownNow();
        }
    }

    @Test
    @DisplayName("Zero switches a limit off")
    void zeroMeansNoLimit() {
        AuthRateLimiter off = new AuthRateLimiter(0, 0, 0, 0, 0, 0, 0, clock);

        for (int i = 0; i < 100; i++) {
            off.login("client", "account");
            off.register("client");
            off.forgotPassword("client", "someone@example.pe");
            off.resetPassword("client");
        }

        assertThat(off.purgeExpired()).isZero();
    }

    @Test
    @DisplayName("Counters whose tries all left their window are dropped from memory")
    void oldCountersAreDropped() {
        limiter.resetPassword("one");          // 15 minutes
        limiter.register("two");               // 1 hour
        limiter.login("three", "account").succeeded();

        clock.advance(Duration.ofMinutes(16));
        // Only the reset one: a login that succeeds leaves nothing behind.
        assertThat(limiter.purgeExpired()).isEqualTo(1);

        clock.advance(Duration.ofHours(1));
        assertThat(limiter.purgeExpired()).isEqualTo(1);
    }

    private static final class MovableClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
