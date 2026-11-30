package pe.collectioneer.social.interfaces.rest;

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

/** V20 corrects the comment counts that deletions never lowered. */
@Testcontainers(disabledWithoutDocker = true)
class CommentCountMigrationTest {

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

    @Test
    @DisplayName("Each note ends with the number of comments it really has")
    void recountsNoteComments() {
        migrate("19");
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword()));
        long author = id("INSERT INTO users (username, email, password_hash, name) VALUES ('a', 'a@x.pe', 'x', 'A')");
        long community = id("INSERT INTO communities (name, description, founder_id) VALUES ('C', 'x', ?)", author);
        long tooHigh = note(community, author, 5);
        long emptied = note(community, author, 2);
        long correct = note(community, author, 0);
        jdbc.update("INSERT INTO comments (author_id, target_type, target_id, body) VALUES (?, 'POST', ?, 'x')",
                author, tooHigh);
        // A comment on a piece with the same number must not count for the note.
        jdbc.update("INSERT INTO comments (author_id, target_type, target_id, body) VALUES (?, 'COLLECTIBLE', ?, 'x')",
                author, emptied);

        migrate("latest");

        assertThat(count(tooHigh)).isEqualTo(1);
        assertThat(count(emptied)).isZero();
        assertThat(count(correct)).isZero();
    }

    private long note(long community, long author, int count) {
        return id("INSERT INTO posts (community_id, author_id, title, content, comments_count) VALUES (?, ?, 't', 'c', ?)",
                community, author, count);
    }

    private int count(long note) {
        return jdbc.queryForObject("SELECT comments_count FROM posts WHERE id = ?", Integer.class, note);
    }
}
