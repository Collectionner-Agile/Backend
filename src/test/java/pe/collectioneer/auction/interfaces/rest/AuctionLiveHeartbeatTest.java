package pe.collectioneer.auction.interfaces.rest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

/**
 * The application's scheduled jobs (settlement, indexing, backfills) share one thread and can
 * hold it for a long time; the streams' keep-alive must not wait for them.
 */
@SpringBootTest(properties = {"auctions.settlement.enabled=false", "realtime.heartbeat-ms=200"})
// No printing of each request: it walks the headers while a heartbeat may be being written.
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DirtiesContext
class AuctionLiveHeartbeatTest {

    /** A scheduled job that does not finish until the test lets it. */
    static class SlowJob {
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch finish = new CountDownLatch(1);

        @Scheduled(initialDelay = 0, fixedDelay = 3_600_000)
        void run() throws InterruptedException {
            started.countDown();
            finish.await(30, TimeUnit.SECONDS);
        }
    }

    @TestConfiguration
    static class Jobs {
        @Bean
        SlowJob slowJob() {
            return new SlowJob();
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private SlowJob slowJob;

    @AfterEach
    void finishJob() {
        slowJob.finish.countDown();
    }

    @Test
    @DisplayName("Heartbeats keep arriving while a scheduled job occupies the shared scheduler")
    void heartbeatDoesNotWaitForOtherJobs() throws Exception {
        assertThat(slowJob.started.await(10, TimeUnit.SECONDS)).isTrue();
        MockHttpServletResponse response = mockMvc.perform(get("/api/v1/auctions/events").param("ids", "1"))
                .andExpect(request().asyncStarted())
                .andReturn().getResponse();

        for (int i = 0; i < 100 && !response.getContentAsString().contains(":ping"); i++) Thread.sleep(30);

        assertThat(response.getContentAsString()).contains(":ping");
    }
}
