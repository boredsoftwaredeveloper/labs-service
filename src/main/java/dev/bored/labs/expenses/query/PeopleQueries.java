package dev.bored.labs.expenses.query;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The reads behind the list of the owner's people. Every statement is filtered by {@code owner_sub}. */
@Component
@RequiredArgsConstructor
public class PeopleQueries {

    private static final String PAGE_SQL = """
            SELECT id, public_id, name, email, is_self
            FROM expenses.person
            WHERE owner_sub = :sub AND id < :before
            ORDER BY id DESC
            LIMIT :limit""";

    private final JdbcClient jdbc;

    /**
     * A person as the list needs it.
     *
     * @param id       the internal id, used only to page
     * @param publicId the id the API shows
     * @param email    the stored address, or null; never returned as is
     */
    public record PersonRow(long id, UUID publicId, String name, String email, boolean self) {
    }

    /** Up to {@code limit} people with an id below {@code before}, newest first. */
    public List<PersonRow> page(UUID sub, long before, int limit) {
        return jdbc.sql(PAGE_SQL)
                .param("sub", sub)
                .param("before", before)
                .param("limit", limit)
                .query((rs, row) -> new PersonRow(
                        rs.getLong("id"), rs.getObject("public_id", UUID.class), rs.getString("name"),
                        rs.getString("email"), rs.getBoolean("is_self")))
                .list();
    }
}
