package pe.collectioneer.recognition.infrastructure.gemini;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import pe.collectioneer.shared.domain.ServiceUnavailableException;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;

/** The read timeout against a real HTTP server: a mocked one never runs the client's timer. */
class GeminiVisionAdapterTimeoutTest {

    private static final Locale SPANISH = Locale.forLanguageTag("es");

    private static final byte[] IMAGE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3};

    private final AtomicInteger requests = new AtomicInteger();
    private final CountDownLatch testOver = new CountDownLatch(1);
    private final ExecutorService threads = Executors.newCachedThreadPool();
    private HttpServer server;

    @AfterEach
    void stopServer() {
        testOver.countDown();
        if (server != null) server.stop(0);
        threads.shutdownNow();
    }

    /** A provider that takes the request and then goes quiet, before or after the response headers. */
    private GeminiVisionAdapter adapterAgainstStalledProvider(boolean sendsHeadersFirst) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(threads);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            if (sendsHeadersFirst) {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, 0);
                OutputStream body = exchange.getResponseBody();
                body.write("{\"candidates\":[".getBytes(StandardCharsets.UTF_8));
                body.flush();
            }
            try {
                testOver.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        return new GeminiVisionAdapter(GeminiVisionAdapter.configure(RestClient.builder(), url, 1),
                new ObjectMapper(), "test-key", "test-model", 1);
    }

    private void assertTimesOutCleanly(GeminiVisionAdapter adapter) {
        assertThatThrownBy(() -> adapter.identify(IMAGE, "image/jpeg", List.of(), SPANISH))
                .isInstanceOfSatisfying(ServiceUnavailableException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo("AI_TIMEOUT"));
        assertThat(requests.get()).as("a slow answer is tried again").isEqualTo(2);
    }

    @Test
    @DisplayName("No answer within the limit is AI_TIMEOUT after another try")
    void silentProvider() throws IOException {
        assertTimesOutCleanly(adapterAgainstStalledProvider(false));
    }

    @Test
    @DisplayName("An answer that stops half way is AI_TIMEOUT after another try, not an internal error")
    void providerThatStallsInTheBody() throws IOException {
        assertTimesOutCleanly(adapterAgainstStalledProvider(true));
    }
}
