package pe.collectioneer.shared.infrastructure.persistence;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.FileSystemResource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The application must be able to set up a new database by itself: with the Flyway settings that
 * ship, every migration runs on an empty PostgreSQL that has the roles Supabase provides.
 * Skipped when Docker is not available.
 */
@Testcontainers(disabledWithoutDocker = true)
class EmptyDatabaseMigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    /** Roles belong to the whole server, so a database without Supabase's needs a server of its own. */
    @Container
    static final PostgreSQLContainer<?> PLAIN = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg18").asCompatibleSubstituteFor("postgres"))
            // As on Railway, the application connects as the superuser "postgres".
            .withUsername("postgres");

    @Test
    @DisplayName("A plain PostgreSQL 18, without any of Supabase's roles, is migrated with no manual step")
    void migratesAPlainPostgres() {
        assertMigrates(PLAIN, PLAIN.getJdbcUrl() + "&socketTimeout=30", "railway");
    }

    /** The Flyway settings of the files that ship (src/test/resources replaces application.yml). */
    private static Map<String, String> shippedFlywaySettings(String profile) {
        Map<String, String> settings = new LinkedHashMap<>();
        List<String> files = new ArrayList<>(List.of("application.yml"));
        if (!profile.isEmpty()) files.add("application-" + profile + ".yml");
        for (String file : files) {
            if (!Files.exists(Path.of("src/main/resources/" + file))) continue;
            YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
            yaml.setResources(new FileSystemResource("src/main/resources/" + file));
            yaml.getObject().forEach((key, value) -> {
                if (key.toString().startsWith("spring.flyway.")) settings.put(key.toString(), value.toString());
            });
        }
        return settings;
    }

    private static String newDatabase(String name) throws SQLException {
        try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword()); Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + name);
            for (String role : List.of("postgres", "anon", "authenticated")) {
                statement.execute("DO $$ BEGIN CREATE ROLE " + role + " NOLOGIN; "
                        + "EXCEPTION WHEN duplicate_object THEN NULL; END $$");
            }
        }
        // The socket timeout turns a migration that waits for ever into a failure.
        return "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/" + name
                + "?socketTimeout=30";
    }

    @ParameterizedTest(name = "profile \"{0}\"")
    @ValueSource(strings = {"", "supabase"})
    void migratesAnEmptyDatabase(String profile) throws SQLException {
        assertMigrates(POSTGRES, newDatabase("empty_" + (profile.isEmpty() ? "default" : profile)), profile);
    }

    @Test
    @DisplayName("A database provisioned as SUPABASE.md describes (V1 and V3-V6) is brought up to date")
    void migratesTheProvisionedDatabase() throws SQLException, IOException {
        String url = newDatabase("provisioned");
        try (Connection connection = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement statement = connection.createStatement()) {
            for (String version : List.of("V1__", "V3__", "V4__", "V5__", "V6__")) {
                try (Stream<Path> files = Files.list(Path.of("src/main/resources/db/migration"))) {
                    Path script = files.filter(file -> file.getFileName().toString().startsWith(version))
                            .findFirst().orElseThrow();
                    statement.execute(Files.readString(script));
                }
            }
        }
        assertMigrates(POSTGRES, url, "supabase");
    }

    private static void assertMigrates(PostgreSQLContainer<?> server, String url, String profile) {
        List<String> properties = new ArrayList<>(List.of("spring.datasource.url=" + url,
                "spring.datasource.username=" + server.getUsername(),
                "spring.datasource.password=" + server.getPassword()));
        shippedFlywaySettings(profile).forEach((key, value) -> properties.add(key + "=" + value));

        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class, FlywayAutoConfiguration.class))
                .withPropertyValues(properties.toArray(String[]::new))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(Flyway.class).info().pending()).isEmpty();
                });
    }
}
