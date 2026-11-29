package pe.collectioneer.auction.interfaces.rest;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** V19 repairs the pieces of auctions that closed before the handover existed. */
@Testcontainers(disabledWithoutDocker = true)
class AuctionHandoverMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    private JdbcTemplate jdbc;
    private long seller;
    private long winner;
    private long community;

    private void migrate(String target) {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                // Needed on an empty database (see application.yml).
                .configuration(Map.of("flyway.postgresql.transactional.lock", "false"))
                .target(target)
                .load()
                .migrate();
    }

    private long id(String sql, Object... args) {
        return jdbc.queryForObject(sql + " RETURNING id", Long.class, args);
    }

    private long user(String name) {
        return id("INSERT INTO users (username, email, password_hash, name) VALUES (?, ?, 'x', ?)",
                name, name + "@collectioneer.pe", name);
    }

    private long piece(String name) {
        return id("INSERT INTO collectibles (owner_id, community_id, name, description, estimated_value) "
                + "VALUES (?, ?, ?, 'x', 100)", seller, community, name);
    }

    /** An auction the piece still points at, as the old settlement left it. */
    private long auction(long piece, boolean closed, Long winnerId, Integer winningBid) {
        long auction = id("INSERT INTO auctions (collectible_id, community_id, auctioneer_id, starting_price, "
                        + "current_highest_bid, deadline, is_open, closed_at, winner_id, winning_bid) "
                        + "VALUES (?, ?, ?, 50, 80, CURRENT_TIMESTAMP, ?, CASE WHEN ? THEN CURRENT_TIMESTAMP END, ?, ?)",
                piece, community, seller, !closed, closed, winnerId, winningBid);
        jdbc.update("UPDATE collectibles SET is_linked_to_process = TRUE, active_auction_id = ? WHERE id = ?",
                auction, piece);
        return auction;
    }

    private Map<String, Object> state(long piece) {
        return jdbc.queryForMap("SELECT owner_id, is_linked_to_process, active_auction_id, active_sale_id "
                + "FROM collectibles WHERE id = ?", piece);
    }

    @Test
    @DisplayName("Won pieces get their handover, ownerless results free the piece, open auctions stay")
    void repairsPiecesLeftTiedToClosedAuctions() {
        migrate("18");
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        seller = user("seller");
        winner = user("winner");
        community = id("INSERT INTO communities (name, description, founder_id) VALUES ('Relojes', 'x', ?)", seller);

        long won = piece("won");
        auction(won, true, winner, 80);
        long winnerGone = piece("winner gone");
        auction(winnerGone, true, null, 80);
        long running = piece("running");
        long runningAuction = auction(running, false, null, null);

        migrate("latest");

        Map<String, Object> sale = jdbc.queryForMap("SELECT * FROM sales");
        assertThat(sale)
                .containsEntry("collectible_id", won)
                .containsEntry("seller_id", seller)
                .containsEntry("buyer_id", winner)
                .containsEntry("status", "RESERVED")
                .containsEntry("version", 0L);
        assertThat(sale.get("price").toString()).isEqualTo("80.00");
        assertThat(sale.get("reserved_at")).isNotNull();
        assertThat(state(won))
                .containsEntry("owner_id", seller)
                .containsEntry("is_linked_to_process", true)
                .containsEntry("active_auction_id", null)
                .containsEntry("active_sale_id", sale.get("id"));
        assertThat(state(winnerGone))
                .containsEntry("is_linked_to_process", false)
                .containsEntry("active_auction_id", null)
                .containsEntry("active_sale_id", null);
        assertThat(state(running))
                .containsEntry("is_linked_to_process", true)
                .containsEntry("active_auction_id", runningAuction)
                .containsEntry("active_sale_id", null);
    }
}
