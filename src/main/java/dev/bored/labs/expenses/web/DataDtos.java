package dev.bored.labs.expenses.web;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.bored.labs.expenses.web.ExpenseDtos.ExpenseRequest;
import dev.bored.labs.expenses.web.ExpenseDtos.SettlementRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.validator.constraints.UniqueElements;

/**
 * The {@code LedgerExport} v1 document that {@code GET /export} returns and {@code POST /import} takes, and the answer
 * of an import. Expenses and payments in it have the shapes of the requests that create them, so an import goes through
 * the same rules. The ids in it are only keys inside the document; the counts, which the account limits bound, are
 * checked by the service.
 */
public final class DataDtos {

    public static final String FORMAT = "LedgerExport";
    public static final int FORMAT_VERSION = 1;

    private DataDtos() {
    }

    /**
     * A person in the document. An export sets {@code emailMasked} and never {@code email}; an import reads
     * {@code email} and ignores {@code emailMasked}. The mapper leaves out the one that is null.
     */
    public record LedgerPerson(
            @NotNull UUID id,
            @NotNull @Size(min = 1, max = 60) @Pattern(regexp = Dtos.PLAIN_TEXT, message = Dtos.PLAIN_TEXT_MESSAGE) String name,
            @NotNull @JsonProperty("isSelf") Boolean isSelf,
            String emailMasked,
            @Size(min = 3, max = 254) @Email(message = "must be a valid email address") String email) {
    }

    public record LedgerGroup(
            @NotNull @Size(min = 1, max = 60) @Pattern(regexp = Dtos.PLAIN_TEXT, message = Dtos.PLAIN_TEXT_MESSAGE) String name,
            @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be a three-letter upper-case currency code") String currency,
            @NotNull @UniqueElements(message = "must list each person once") List<@NotNull UUID> memberIds,
            @NotNull List<@NotNull @Valid ExpenseRequest> expenses,
            @NotNull List<@NotNull @Valid SettlementRequest> settlements) {
    }

    public record LedgerExport(
            @NotNull String format,
            @NotNull Integer formatVersion,
            Instant exportedAt,
            @NotNull List<@NotNull @Valid LedgerPerson> people,
            @NotNull List<@NotNull @Valid LedgerGroup> groups) {
    }

    public record ImportResult(int peopleCreated, int groupsCreated, int expensesCreated, int settlementsCreated) {
    }
}
