package pe.collectioneer.auction.interfaces.rest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import pe.collectioneer.CollectioneerApplication;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Stopping a real server with a client watching. It starts its own application (and its own
 * database) because it closes it.
 */
class AuctionLiveShutdownTest {

    @Test
    @DisplayName("An open live stream does not delay stopping the application, and its client sees it end")
    void openStreamDoesNotDelayShutdown() throws Exception {
        ConfigurableApplicationContext application = new SpringApplicationBuilder(CollectioneerApplication.class).run(
                "--server.port=0",
                "--auctions.settlement.enabled=false",
                "--spring.datasource.url=jdbc:h2:mem:live_shutdown;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;"
                        + "DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE");
        try {
            String port = application.getEnvironment().getProperty("local.server.port");
            HttpResponse<InputStream> stream = HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auctions/events?ids=1"))
                            .timeout(Duration.ofSeconds(10)).build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            assertThat(stream.statusCode()).isEqualTo(200);
            BufferedReader lines = new BufferedReader(new InputStreamReader(stream.body(), StandardCharsets.UTF_8));
            assertThat(lines.readLine()).isEqualTo("event:ready");

            long started = System.nanoTime();
            application.close();
            Duration took = Duration.ofNanos(System.nanoTime() - started);

            assertThat(took).isLessThan(Duration.ofSeconds(10));
            // The response finished properly: the client reads to its end without an error.
            assertThat(lines.lines().count()).isPositive();
        } finally {
            application.close();
        }
    }
}
