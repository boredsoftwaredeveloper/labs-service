package dev.bored.labs.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Base class of the integration tests: the whole application on its production configuration, against a real
 * PostgreSQL. All subclasses share one cached context, and every test starts with an empty ledger.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
public abstract class AbstractIntegrationTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcClient jdbc;

    protected LedgerFixtures fx;

    /** Deleting the owners cascades to everything they own, so no test sees another one's rows. */
    @BeforeEach
    void emptyTheLedger() {
        jdbc.sql("DELETE FROM expenses.ledger_owner").update();
        fx = new LedgerFixtures(jdbc);
    }
}
