package pe.collectioneer.identity.interfaces.rest;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pe.collectioneer.shared.domain.RateLimitExceededException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Sliding-window limits on the public account routes: password guessing, account creation, recovery
 * e-mails and recovery codes. A limit of 0 is off.
 *
 * <p>The counters are in memory: they start empty after a restart, and each instance counts on its
 * own. With more than one instance they have to move to the database, as the recognition limits did.
 *
 * <p>"Client" is the caller's address as {@code AuctionStreamHub.clientKey} groups it. Behind a proxy
 * that the container does not trust, every caller would share one address and so one budget.
 */
@Component
public class AuthRateLimiter {

    private static final Duration QUARTER_HOUR = Duration.ofMinutes(15);
    private static final Duration HOUR = Duration.ofHours(1);
    /** Longest e-mail address; keeps a huge "user name" from being held in memory. */
    private static final int MAX_NAME_LENGTH = 254;

    private final int loginPerClient;
    private final int loginPerClientAccount;
    private final int loginPerAccount;
    private final int registerPerClient;
    private final int forgotPerClient;
    private final int forgotPerEmail;
    private final int resetPerClient;
    private final Clock clock;
    private final Map<String, Tries> counters = new ConcurrentHashMap<>();

    @Autowired
    public AuthRateLimiter(
            @Value("${auth.rate-limit.login.per-client:30}") int loginPerClient,
            @Value("${auth.rate-limit.login.per-client-account:10}") int loginPerClientAccount,
            @Value("${auth.rate-limit.login.per-account:50}") int loginPerAccount,
            @Value("${auth.rate-limit.register.per-client:20}") int registerPerClient,
            @Value("${auth.rate-limit.forgot-password.per-client:10}") int forgotPerClient,
            @Value("${auth.rate-limit.forgot-password.per-email:3}") int forgotPerEmail,
            @Value("${auth.rate-limit.reset-password.per-client:10}") int resetPerClient) {
        this(loginPerClient, loginPerClientAccount, loginPerAccount, registerPerClient,
                forgotPerClient, forgotPerEmail, resetPerClient, Clock.systemUTC());
    }

    AuthRateLimiter(int loginPerClient, int loginPerClientAccount, int loginPerAccount, int registerPerClient,
                    int forgotPerClient, int forgotPerEmail, int resetPerClient, Clock clock) {
        this.loginPerClient = loginPerClient;
        this.loginPerClientAccount = loginPerClientAccount;
        this.loginPerAccount = loginPerAccount;
        this.registerPerClient = registerPerClient;
        this.forgotPerClient = forgotPerClient;
        this.forgotPerEmail = forgotPerEmail;
        this.resetPerClient = resetPerClient;
        this.clock = clock;
    }

    /**
     * Takes a try before the password is checked, so that guesses sent at once cannot all get past
     * the count. The caller gives it back with {@link Attempt#succeeded()}: only failures add up.
     *
     * <p>Three counts. The one for a client on one account is the smallest, so that a single client
     * runs out before it can block the account's owner; the one for the account holds guesses spread
     * over many clients. They are checked in this order, and a refusal takes nothing from the later
     * ones.
     */
    public Attempt login(String client, String identifier) {
        String account = normalise(identifier);
        Runnable byClient = take("login-client:" + client, loginPerClient, QUARTER_HOUR);
        Runnable byClientAccount =
                take("login-pair:" + client + " " + account, loginPerClientAccount, QUARTER_HOUR);
        Runnable byAccount = take("login-account:" + account, loginPerAccount, QUARTER_HOUR);
        return () -> {
            byClient.run();
            byClientAccount.run();
            byAccount.run();
        };
    }

    public void register(String client) {
        take("register-client:" + client, registerPerClient, HOUR);
    }

    /** Counted whether or not the address has an account, so a refusal tells nothing about it. */
    public void forgotPassword(String client, String email) {
        take("forgot-client:" + client, forgotPerClient, HOUR);
        take("forgot-email:" + normalise(email), forgotPerEmail, HOUR);
    }

    public void resetPassword(String client) {
        take("reset-client:" + client, resetPerClient, QUARTER_HOUR);
    }

    /** Drops the counters with no try left in their window; returns how many. */
    @Scheduled(initialDelay = 60000L, fixedDelay = 60000L)
    public int purgeExpired() {
        Instant now = clock.instant();
        AtomicInteger dropped = new AtomicInteger();
        for (String key : counters.keySet()) {
            counters.computeIfPresent(key, (k, tries) -> {
                tries.forget(now);
                if (!tries.at.isEmpty()) return tries;
                dropped.incrementAndGet();
                return null;
            });
        }
        return dropped.get();
    }

    /** Counts one try, or refuses it. Returns how to give it back. */
    private Runnable take(String key, int limit, Duration window) {
        if (limit <= 0) return () -> { };
        Instant now = clock.instant();
        AtomicLong waitSeconds = new AtomicLong(-1);
        // Read and written inside compute: nothing else touches this counter meanwhile.
        counters.compute(key, (k, existing) -> {
            Tries tries = existing != null ? existing : new Tries(window);
            tries.forget(now);
            if (tries.at.size() < limit) {
                tries.at.addLast(now);
            } else {
                Duration wait = Duration.between(now, tries.at.getFirst().plus(window));
                waitSeconds.set(Math.max(1, wait.toSeconds()));
            }
            return tries;
        });
        if (waitSeconds.get() >= 0) {
            throw new RateLimitExceededException(
                    "Demasiados intentos. Espera un momento antes de volver a intentarlo.", waitSeconds.get());
        }
        return () -> counters.computeIfPresent(key, (k, tries) -> {
            tries.at.removeLastOccurrence(now);
            return tries.at.isEmpty() ? null : tries;
        });
    }

    private static String normalise(String name) {
        String trimmed = name.trim().toLowerCase(Locale.ROOT);
        return trimmed.length() > MAX_NAME_LENGTH ? trimmed.substring(0, MAX_NAME_LENGTH) : trimmed;
    }

    /** When each try still in the window was made, oldest first. */
    private static final class Tries {
        private final Duration window;
        private final Deque<Instant> at = new ArrayDeque<>();

        private Tries(Duration window) {
            this.window = window;
        }

        private void forget(Instant now) {
            Instant start = now.minus(window);
            while (!at.isEmpty() && !at.getFirst().isAfter(start)) at.removeFirst();
        }
    }

    public interface Attempt {
        void succeeded();
    }
}
