package dev.bored.labs.expenses.query;

import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The reads behind the home screen and the owner's profile. Reads are plain SQL through {@code JdbcClient}, outside a
 * transaction: one statement is one round trip to a database that is far from the service. Every statement is filtered
 * by {@code owner_sub}.
 */
@Component
@RequiredArgsConstructor
public class OverviewQueries {

    private static final String ME_SQL = """
            SELECT p.public_id, p.name, o.default_currency
            FROM expenses.ledger_owner o
            JOIN expenses.person p ON p.owner_sub = o.owner_sub AND p.is_self
            WHERE o.owner_sub = :sub""";

    private final JdbcClient jdbc;

    /**
     * The owner's profile.
     *
     * @param selfPersonId    the public id of the owner's own person record
     * @param label           the name of that record
     * @param defaultCurrency the preferred currency, or null until one is chosen
     */
    public record MeRow(UUID selfPersonId, String label, String defaultCurrency) {
    }

    /** The profile, or empty while the account has no ledger yet. */
    public Optional<MeRow> me(UUID sub) {
        return jdbc.sql(ME_SQL)
                .param("sub", sub)
                .query((rs, row) -> new MeRow(
                        rs.getObject("public_id", UUID.class), rs.getString("name"), rs.getString("default_currency")))
                .optional();
    }
}
