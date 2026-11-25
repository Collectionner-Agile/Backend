package pe.collectioneer.catalog.interfaces.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import pe.collectioneer.identity.application.dto.RegisterUserRequest;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Paged, filtered catalogue and auction lists computed by the server. */
@SpringBootTest(properties = "auctions.settlement.enabled=false")
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
class CatalogPagingIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbc;

    private static String ana;
    private static String beto;
    private static final List<Long> auctions = new ArrayList<>();

    private String register(String username) throws Exception {
        RegisterUserRequest request = new RegisterUserRequest(username, username + "@collectioneer.pe", "Password123!", username);
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private long piece(String bearer, String name, String category, int value) throws Exception {
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/collectibles")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"description\":\"Pieza\",\"communityId\":1,\"value\":" + value
                                + ",\"category\":\"" + category + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private JsonNode page(String url) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get(url)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @BeforeEach
    void seed() throws Exception {
        if (ana != null) return;
        ana = register("ana");
        beto = register("beto");
        piece(ana, "Carta Pokémon Charizard 1999", "TCG & Cartas", 900);
        piece(ana, "Pokemon Blastoise holo", "TCG & Cartas", 300);
        piece(ana, "Omega Speedmaster", "Relojes", 5000);
        long lego = piece(beto, "LEGO Millennium Falcon", "Lego & Sets", 1200);
        long n64 = piece(beto, "Nintendo 64", "Consolas", 250);
        for (long piece : List.of(lego, n64)) {
            auctions.add(objectMapper.readTree(mockMvc.perform(post("/api/v1/auctions")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + beto)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"collectibleId\":" + piece + ",\"startingPrice\":100,\"durationHours\":" + (piece == lego ? 2 : 5) + "}"))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong());
        }
    }

    @Test
    @DisplayName("Words match regardless of accents and must all appear")
    void textSearch() throws Exception {
        JsonNode pokemon = page("/api/v1/collectibles/search?q=pokemon");
        assertThat(pokemon.get("items")).hasSize(2);
        assertThat(page("/api/v1/collectibles/search?q=Pokémon charizard").get("items")).singleElement()
                .satisfies(item -> assertThat(item.get("name").asText()).startsWith("Carta Pokémon"));
        JsonNode wildcard = objectMapper.readTree(mockMvc.perform(get("/api/v1/collectibles/search").param("q", "%_"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(wildcard.get("items")).as("LIKE wildcards are not search terms").hasSize(5);
    }

    @Test
    @DisplayName("Category by taxonomy slug, owner filter, sorting and pages with hasNext")
    void filtersAndPages() throws Exception {
        assertThat(page("/api/v1/collectibles/search?category=carta-tcg").get("items")).hasSize(2);
        JsonNode bySeller = page("/api/v1/collectibles/search?ownerId=" + jdbc.queryForObject(
                "SELECT id FROM users WHERE username = 'beto'", Long.class));
        assertThat(bySeller.get("items")).hasSize(2);

        JsonNode first = page("/api/v1/collectibles/search?sort=value_desc&size=2");
        assertThat(first.get("hasNext").asBoolean()).isTrue();
        assertThat(first.get("items").get(0).get("name").asText()).isEqualTo("Omega Speedmaster");
        JsonNode last = page("/api/v1/collectibles/search?sort=value_desc&size=2&page=2");
        assertThat(last.get("items")).hasSize(1);
        assertThat(last.get("hasNext").asBoolean()).isFalse();

        mockMvc.perform(get("/api/v1/collectibles/search?size=500"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_PAGE_SIZE"));
        mockMvc.perform(get("/api/v1/collectibles/search?sort=random"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_SORT"));
    }

    @Test
    @DisplayName("Totals per category come from the server")
    void stats() throws Exception {
        JsonNode stats = page("/api/v1/collectibles/stats");
        assertThat(stats.get("pieces").asLong()).isEqualTo(5);
        assertThat(stats.get("value").decimalValue()).isEqualByComparingTo("7650");
        assertThat(stats.get("categories").get(0).get("slug").asText()).isEqualTo("carta-tcg");
        assertThat(stats.get("categories").get(0).get("pieces").asLong()).isEqualTo(2);
    }

    @Test
    @DisplayName("Auctions page by status: open closing soonest first, closed once past the deadline")
    void auctionPages() throws Exception {
        JsonNode open = page("/api/v1/auctions/search?status=open");
        assertThat(open.get("items")).hasSize(2);
        assertThat(open.get("items").get(0).get("id").asLong()).isEqualTo(auctions.get(0));

        jdbc.update("UPDATE auctions SET deadline = ? WHERE id = ?", Timestamp.from(Instant.now().minusSeconds(10)), auctions.get(1));
        assertThat(page("/api/v1/auctions/search?status=open").get("items")).hasSize(1);
        assertThat(page("/api/v1/auctions/search?status=closed").get("items")).singleElement()
                .satisfies(a -> assertThat(a.get("id").asLong()).isEqualTo(auctions.get(1)));
        assertThat(page("/api/v1/auctions/search?status=all&size=1").get("hasNext").asBoolean()).isTrue();
        mockMvc.perform(get("/api/v1/auctions/search?status=cancelled"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_AUCTION_STATUS"));
    }
}
