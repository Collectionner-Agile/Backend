package pe.collectioneer.auction.interfaces.rest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.FileSystemResource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Real server behind a proxy on a private address (here: this machine): the per-client limit
 * must count the addresses the proxy forwards, not the proxy itself.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"auctions.settlement.enabled=false", "realtime.max-connections-per-client=1"})
@DirtiesContext
class AuctionLiveBehindProxyTest {

    /** src/test/resources replaces application.yml, so take the setting from the one that ships. */
    @DynamicPropertySource
    static void proxySettingsThatShip(DynamicPropertyRegistry registry) {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new FileSystemResource("src/main/resources/application.yml"));
        String strategy = yaml.getObject().getProperty("server.forward-headers-strategy", "none");
        registry.add("server.forward-headers-strategy", () -> strategy);
    }

    @LocalServerPort private int port;

    private final HttpClient http = HttpClient.newHttpClient();
    private final List<InputStream> streams = new ArrayList<>();

    @AfterEach
    void closeStreams() throws IOException {
        for (InputStream stream : streams) stream.close();
    }

    /** Opens the stream as the proxy would for this client and returns the status. */
    private int watch(String forwardedFor) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/v1/auctions/events?ids=1"))
                .header("Accept", "text/event-stream")
                .header("X-Forwarded-For", forwardedFor)
                .timeout(Duration.ofSeconds(10))
                .build();
        HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        streams.add(response.body());
        return response.statusCode();
    }

    @Test
    @DisplayName("Clients behind the same proxy are limited one by one, not all together")
    void limitsEachForwardedClient() throws Exception {
        assertThat(watch("203.0.113.7")).isEqualTo(200);
        // Over a real connection too, the first thing the client reads is that it is subscribed.
        BufferedReader first = new BufferedReader(new InputStreamReader(streams.get(0), StandardCharsets.UTF_8));
        assertThat(CompletableFuture.supplyAsync(() -> first.lines()
                        .filter(line -> line.startsWith("event:")).findFirst().orElse(""))
                .get(10, TimeUnit.SECONDS))
                .isEqualTo("event:ready");
        assertThat(watch("198.51.100.4")).isEqualTo(200);
        assertThat(watch("203.0.113.7")).isEqualTo(429);
        // What a client writes to the left of the proxy's entry is not believed.
        assertThat(watch("192.0.2.55, 198.51.100.4")).isEqualTo(429);
    }
}
