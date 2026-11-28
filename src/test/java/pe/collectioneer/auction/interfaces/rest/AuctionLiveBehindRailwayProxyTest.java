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

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Railway's proxy names the client in X-Real-IP, and ends any request after 15 minutes
 * (https://docs.railway.com/networking/public-networking/specs-and-limits). The settings of
 * the "railway" profile must fit both.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"auctions.settlement.enabled=false", "realtime.max-connections-per-client=1"})
@DirtiesContext
class AuctionLiveBehindRailwayProxyTest {

    /** What a client could be mistaken for if the wrong header were read. */
    private static final String PROXY_ADDRESS = "152.55.178.2";

    private static Properties shipped(String file) {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        Path path = Path.of("src/main/resources/" + file);
        if (!Files.exists(path)) return new Properties();
        yaml.setResources(new FileSystemResource(path));
        return yaml.getObject();
    }

    @DynamicPropertySource
    static void proxySettingsThatShip(DynamicPropertyRegistry registry) {
        String strategy = shipped("application.yml").getProperty("server.forward-headers-strategy", "none");
        registry.add("server.forward-headers-strategy", () -> strategy);
        String header = shipped("application-railway.yml")
                .getProperty("server.tomcat.remoteip.remote-ip-header", "X-Forwarded-For");
        registry.add("server.tomcat.remoteip.remote-ip-header", () -> header);
    }

    @LocalServerPort private int port;

    private final HttpClient http = HttpClient.newHttpClient();
    private final List<InputStream> streams = new ArrayList<>();

    @AfterEach
    void closeStreams() throws IOException {
        for (InputStream stream : streams) stream.close();
    }

    private int watch(String client) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/v1/auctions/events?ids=1"))
                .header("Accept", "text/event-stream")
                .header("X-Real-IP", client)
                .header("X-Forwarded-For", PROXY_ADDRESS)
                .timeout(Duration.ofSeconds(10))
                .build();
        HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        streams.add(response.body());
        return response.statusCode();
    }

    @Test
    @DisplayName("Behind Railway's proxy, clients are limited one by one, not all together")
    void limitsEachClient() throws Exception {
        assertThat(watch("203.0.113.7")).isEqualTo(200);
        assertThat(watch("198.51.100.4")).as("a second, different client").isEqualTo(200);
        assertThat(watch("203.0.113.7")).as("the first client again").isEqualTo(429);
    }

    @Test
    @DisplayName("Live streams end on their own before Railway cuts the request")
    void streamsEndBeforeRailwaysLimit() {
        String timeout = shipped("application-railway.yml").getProperty("realtime.timeout-ms", "1800000");
        Matcher defaultValue = Pattern.compile("(?:\\$\\{[A-Z_]+:)?(\\d+)}?").matcher(timeout);
        assertThat(defaultValue.matches()).as("a number, or a placeholder with a default: %s", timeout).isTrue();
        assertThat(Duration.ofMillis(Long.parseLong(defaultValue.group(1)))).isLessThan(Duration.ofMinutes(15));
    }
}
