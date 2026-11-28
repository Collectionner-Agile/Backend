package pe.collectioneer.auction.interfaces.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pe.collectioneer.auction.application.usecase.CloseExpiredAuctionsUseCase;
import pe.collectioneer.auction.infrastructure.realtime.AuctionStreamHub;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Live auction updates over Server-Sent Events, from the bid request to the watching client. */
@SpringBootTest(properties = {"auctions.settlement.enabled=false", "realtime.max-connections=3",
        "realtime.max-connections-per-client=2"})
// No printing of each request: it walks the response's headers while the stream's writer may use them.
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class AuctionLiveIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CloseExpiredAuctionsUseCase closer;
    @Autowired private AuctionStreamHub hub;

    private String seller;
    private String bob;

    @BeforeEach
    void setUp() throws Exception {
        seller = register("seller");
        bob = register("bob");
    }

    private String register(String username) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(username, username + "@collectioneer.pe", "Password123!", username);
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private long auction(String name) throws Exception {
        long piece = objectMapper.readTree(mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"description\":\"x\",\"communityId\":1,\"value\":100,\"category\":\"Relojes\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auctions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + seller)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"collectibleId\":" + piece + ",\"startingPrice\":100,\"durationHours\":1}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    /**
     * Waits (events are written on a background thread, piece by piece) until the stream has the
     * whole event containing {@code text}: events end with a blank line.
     */
    private static String awaitStream(MockHttpServletResponse response, String text) throws Exception {
        for (int i = 0; i < 100; i++) {
            String body = response.getContentAsString();
            int at = body.indexOf(text);
            if (at >= 0 && body.indexOf("\n\n", at) >= 0) return body;
            Thread.sleep(30);
        }
        return response.getContentAsString();
    }

    @Test
    @DisplayName("A watcher sees ready, then the bid, then the result, without reloading")
    void bidAndResult() throws Exception {
        long auction = auction("Omega Speedmaster");
        MvcResult stream = mockMvc.perform(get("/api/v1/auctions/" + auction + "/events"))
                .andExpect(request().asyncStarted())
                .andReturn();
        MockHttpServletResponse response = stream.getResponse();
        assertThat(response.getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
        assertThat(response.getHeader("X-Accel-Buffering")).isEqualTo("no");
        assertThat(awaitStream(response, "event:ready")).contains("\"auctionIds\":[" + auction + "]");

        mockMvc.perform(post("/api/v1/auctions/bids")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bob)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"auctionId\":" + auction + ",\"amount\":150}"))
                .andExpect(status().isCreated());
        String afterBid = awaitStream(response, "event:bid");
        assertThat(afterBid).contains("event:bid").contains("\"amount\":150").contains("\"bidCount\":1")
                .contains("\"bidderName\":\"bob\"").doesNotContain("\"sold\"");

        jdbc.update("UPDATE auctions SET deadline = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(5)), auction);
        closer.run();
        assertThat(awaitStream(response, "event:closed")).contains("\"sold\":true").contains("\"winnerName\":\"bob\"")
                .contains("\"winningBid\":150");
    }

    @Test
    @DisplayName("Several auctions on one stream; only their events arrive; a withdrawal is announced")
    void manyAndCancelled() throws Exception {
        long watched = auction("Casio F91W");
        long other = auction("Seiko 5");
        MvcResult stream = mockMvc.perform(get("/api/v1/auctions/events").param("ids", watched + "," + other))
                .andExpect(request().asyncStarted())
                .andReturn();
        MockHttpServletResponse response = stream.getResponse();
        awaitStream(response, "event:ready");

        mockMvc.perform(delete("/api/v1/auctions/" + other).header(HttpHeaders.AUTHORIZATION, "Bearer " + seller))
                .andExpect(status().isNoContent());
        assertThat(awaitStream(response, "event:cancelled")).contains("\"auctionId\":" + other);

        long unrelated = auction("Nintendo 64");
        mockMvc.perform(post("/api/v1/auctions/bids")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bob)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"auctionId\":" + unrelated + ",\"amount\":120}"))
                .andExpect(status().isCreated());
        Thread.sleep(200);
        assertThat(response.getContentAsString()).doesNotContain("event:bid");
    }

    @Test
    @DisplayName("Unknown auctions, too many ids and too many connections are refused clearly")
    void limits() throws Exception {
        mockMvc.perform(get("/api/v1/auctions/999999/events")).andExpect(status().isNotFound());
        String fiftyOne = LongStream.rangeClosed(1, 51).mapToObj(Long::toString).collect(Collectors.joining(","));
        mockMvc.perform(get("/api/v1/auctions/events").param("ids", fiftyOne))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_AUCTION_IDS"));

        long auction = auction("Lego Falcon");
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(watch(auction, "203.0.113.7")).andExpect(request().asyncStarted());
        }
        // One origin cannot take every slot; the app sends this Accept header and must still read the error.
        mockMvc.perform(watch(auction, "203.0.113.7").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMIT_EXCEEDED"));
        mockMvc.perform(watch(auction, "198.51.100.4")).andExpect(request().asyncStarted());
        assertThat(hub.connections()).isEqualTo(3);
        mockMvc.perform(watch(auction, "192.0.2.9"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("REALTIME_BUSY"));
    }

    private static MockHttpServletRequestBuilder watch(long auction, String address) {
        return get("/api/v1/auctions/" + auction + "/events").with(request -> {
            request.setRemoteAddr(address);
            return request;
        });
    }
}
