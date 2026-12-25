package dev.bored.labs.expenses.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The guard at the top of migration V20261225.2: the old model is dropped only while it holds no data. It runs on a
 * container of its own, because it has to stop halfway through the migrations.
 */
class MigrationGuardIT {

    private static Flyway flyway(PostgreSQLContainer<?> pg, String target) {
        return Flyway.configure()
                .dataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword())
                .locations("classpath:db/migration/expenses")
                .target(target)
                .load();
    }

    private static List<String> tables(JdbcClient jdbc) {
        return jdbc.sql("SELECT tablename FROM pg_tables WHERE schemaname = 'expenses'").query(String.class).list();
    }

    @Test
    void theOldModelIsReplacedOnlyWhileItHoldsNoData() {
        try (PostgreSQLContainer<?> pg = new PostgreSQLContainer<>(DockerImageName.parse("postgres:17-alpine"))) {
            pg.start();
            JdbcClient jdbc = JdbcClient.create(new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword()));
            flyway(pg, "20261225.1").migrate();
            jdbc.sql("INSERT INTO expenses.app_user (email, created_at) VALUES ('someone@example.com', now())").update();

            assertThatThrownBy(() -> flyway(pg, "latest").migrate())
                    .hasMessageContaining("expenses.app_user is not empty");
            assertThat(tables(jdbc)).contains("app_user", "expense_group", "expense", "settlement")
                    .doesNotContain("ledger_owner", "person");

            jdbc.sql("DELETE FROM expenses.app_user").update();
            flyway(pg, "latest").migrate();

            assertThat(tables(jdbc)).contains("ledger_owner", "person", "expense_group", "settlement")
                    .doesNotContain("app_user");
        }
    }
}
