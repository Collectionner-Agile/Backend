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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Behind Fly's proxy the right-most X-Forwarded-For entry is the application's own public address,
 * and the client's address is in Fly-Client-IP
 * (https://fly.io/docs/networking/request-headers/). With the settings of fly.toml, the
 * per-client limit must still count clients one by one.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"auctions.settlement.enabled=false", "realtime.max-connections-per-client=1"})
@DirtiesContext
class AuctionLiveBehindFlyProxyTest {

    private static final String APP_PUBLIC_ADDRESS = "66.241.124.10";

    @DynamicPropertySource
    static void proxySettingsThatShip(DynamicPropertyRegistry registry) throws IOException {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new FileSystemResource("src/main/resources/application.yml"));
        String strategy = yaml.getObject().getProperty("server.forward-headers-strategy", "none");
        registry.add("server.forward-headers-strategy", () -> strategy);
        // fly.toml sets it as an environment variable; without one, Tomcat reads X-Forwarded-For.
        String header = flyVariable("SERVER_TOMCAT_REMOTEIP_REMOTEIPHEADER", "X-Forwarded-For");
        registry.add("server.tomcat.remoteip.remote-ip-header", () -> header);
    }

    private static String flyVariable(String name, String otherwise) throws IOException {
        Path file = Path.of("fly.toml");
        if (!Files.exists(file)) return otherwise;
        Matcher matcher = Pattern.compile("(?m)^\\s*" + name + "\\s*=\\s*\"([^\"]*)\"").matcher(Files.readString(file));
        return matcher.find() ? matcher.group(1) : otherwise;
    }

    @LocalServerPort private int port;

    private final HttpClient http = HttpClient.newHttpClient();
    private final List<InputStream> streams = new ArrayList<>();

    @AfterEach
    void closeStreams() throws IOException {
        for (InputStream stream : streams) stream.close();
    }

    /** Opens a stream with the headers Fly's proxy sends for this client, and returns the status. */
    private int watch(String client) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/v1/auctions/events?ids=1"))
                .header("Accept", "text/event-stream")
                .header("Fly-Client-IP", client)
                .header("X-Forwarded-For", client + ", " + APP_PUBLIC_ADDRESS)
                .timeout(Duration.ofSeconds(10))
                .build();
        HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        streams.add(response.body());
        return response.statusCode();
    }

    @Test
    @DisplayName("Behind Fly's proxy, clients are limited one by one, not all together")
    void limitsEachClient() throws Exception {
        assertThat(watch("203.0.113.7")).isEqualTo(200);
        assertThat(watch("198.51.100.4")).as("a second, different client").isEqualTo(200);
        assertThat(watch("203.0.113.7")).as("the first client again").isEqualTo(429);
    }
}
