package pe.collectioneer.shared.infrastructure.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** V21-V23 (HU07, HU09, HU11) over a database that is already in use, as on a redeploy. */
@Testcontainers(disabledWithoutDocker = true)
class ExchangeRatingConditionMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    private JdbcTemplate jdbc;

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

    @Test
    @DisplayName("HU07 HU09 HU11: an existing database keeps its data and gains the new rules")
    void upgradesADatabaseInUse() {
        migrate("20");
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        long first = user("first");
        long second = user("second");
        long community = id("INSERT INTO communities (name, description, founder_id) VALUES ('C', 'x', ?)", first);
        long piece = id("INSERT INTO collectibles (owner_id, community_id, name, description, estimated_value) "
                + "VALUES (?, ?, 'p', 'x', 100)", first, community);
        for (String target : new String[]{"auction", "collectible", "sale"}) {
            notification(first, target);
        }

        migrate("latest");

        assertThat(jdbc.queryForMap("SELECT active_exchange_id, ai_condition_score, ai_condition_assessed_at "
                + "FROM collectibles WHERE id = ?", piece).values()).containsOnlyNulls();
        notification(second, "exchange");
        notification(second, "profile");
        assertRefused(() -> notification(second, "somewhere"));

        exchange(first, second, 1, 2, "PENDING", false);
        // One pending exchange per offered piece; finished ones do not count.
        assertRefused(() -> exchange(first, second, 1, 3, "PENDING", false));
        exchange(first, second, 1, 3, "REJECTED", true);
        assertRefused(() -> exchange(first, first, 4, 5, "PENDING", false));
        assertRefused(() -> exchange(first, second, 6, 7, "ACCEPTED", false));

        rating(1, first, second, 5);
        assertRefused(() -> rating(1, first, second, 4));
        rating(1, second, first, 4);
        assertRefused(() -> rating(2, first, first, 5));
        assertRefused(() -> rating(3, first, second, 6));

        assertRefused(() -> jdbc.update("UPDATE collectibles SET ai_condition_score = 7, "
                + "ai_condition_assessed_at = CURRENT_TIMESTAMP WHERE id = ?", piece));
        assertRefused(() -> jdbc.update("UPDATE collectibles SET ai_condition_score = 8 WHERE id = ?", piece));
        assertRefused(() -> jdbc.update("UPDATE collectibles SET ai_condition_assessed_at = CURRENT_TIMESTAMP "
                + "WHERE id = ?", piece));
        assertRefused(() -> jdbc.update("INSERT INTO condition_assessments (id, user_id, score, assessed_at) "
                + "VALUES (gen_random_uuid(), ?, 9, CURRENT_TIMESTAMP)", first));

        assertThat(jdbc.queryForList("SELECT relname FROM pg_class WHERE relrowsecurity "
                + "AND relname IN ('exchanges', 'ratings', 'condition_assessments')", String.class)).hasSize(3);
    }

    private void notification(long userId, String target) {
        jdbc.update("INSERT INTO notifications (user_id, type, title, body, target_type, target_id) "
                + "VALUES (?, 'X', 't', 'b', ?, 1)", userId, target);
    }

    private void exchange(long proposer, long recipient, long offered, long requested, String status, boolean resolved) {
        jdbc.update("INSERT INTO exchanges (proposer_id, recipient_id, offered_collectible_id, "
                        + "requested_collectible_id, offered_name, requested_name, status, resolved_at) "
                        + "VALUES (?, ?, ?, ?, 'a', 'b', ?, CASE WHEN ? THEN CURRENT_TIMESTAMP END)",
                proposer, recipient, offered, requested, status, resolved);
    }

    private void rating(long operation, long rater, long rated, int score) {
        jdbc.update("INSERT INTO ratings (operation_type, operation_id, rater_id, rated_id, score) "
                + "VALUES ('SALE', ?, ?, ?, ?)", operation, rater, rated, score);
    }

    private static void assertRefused(Runnable write) {
        assertThatThrownBy(write::run).isInstanceOf(DataIntegrityViolationException.class);
    }
}
