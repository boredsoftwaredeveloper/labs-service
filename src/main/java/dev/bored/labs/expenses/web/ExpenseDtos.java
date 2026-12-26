package dev.bored.labs.expenses.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.bored.labs.expenses.domain.SplitType;
import dev.bored.labs.expenses.logic.Money;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The request and response shapes of the expenses, payments, balances and activity of the contract
 * ({@code docs/api/hisab-barabar-v1.openapi.yaml}). Money is a {@code Long} that must be present, because a missing
 * number must not turn into 0. A date is a {@code String} in a request: the JSON mapper would also read a timestamp, an
 * array and a plain number as a date, so {@code Dates} reads it. The mapper leaves null properties out, so the ones the
 * contract requires even when null are marked to be written anyway.
 */
public final class ExpenseDtos {

    private ExpenseDtos() {
    }

    /** What an expense is made of, as the create request, the update request and the import all carry it. */
    public interface ExpenseInput {

        String description();

        Long amountMinor();

        UUID paidByPersonId();

        SplitType splitType();

        String date();

        List<SplitRequest> splits();
    }

    /** One participant of an expense; an export carries the same shape, so a missing value is written as null. */
    public record SplitRequest(
            @NotNull UUID personId,
            @JsonInclude(JsonInclude.Include.ALWAYS) @Min(0) @Max(Money.MAX_MINOR) Long value) {
    }

    public record ExpenseRequest(
            @NotNull @Size(min = 1, max = 100) @Pattern(regexp = Dtos.PLAIN_TEXT, message = Dtos.PLAIN_TEXT_MESSAGE)
            String description,
            @NotNull @Min(1) @Max(Money.MAX_MINOR) Long amountMinor,
            @NotNull UUID paidByPersonId,
            @NotNull SplitType splitType,
            @NotNull String date,
            @NotNull @Size(min = 1, max = 30) List<@NotNull @Valid SplitRequest> splits) implements ExpenseInput {
    }

    public record ExpenseUpdateRequest(
            @NotNull @Size(min = 1, max = 100) @Pattern(regexp = Dtos.PLAIN_TEXT, message = Dtos.PLAIN_TEXT_MESSAGE)
            String description,
            @NotNull @Min(1) @Max(Money.MAX_MINOR) Long amountMinor,
            @NotNull UUID paidByPersonId,
            @NotNull SplitType splitType,
            @NotNull String date,
            @NotNull @Size(min = 1, max = 30) List<@NotNull @Valid SplitRequest> splits,
            @NotNull @PositiveOrZero Long version) implements ExpenseInput {
    }

    public record ExpenseSplitDto(
            UUID personId,
            @JsonInclude(JsonInclude.Include.ALWAYS) Long value,
            long owedMinor) {
    }

    public record ExpenseDto(
            UUID id, long version, String description, long amountMinor, UUID paidByPersonId, SplitType splitType,
            LocalDate date, List<ExpenseSplitDto> splits) {
    }

    public record ExpensePage(List<ExpenseDto> items, @JsonInclude(JsonInclude.Include.ALWAYS) String nextBefore) {
    }

    public record SettlementRequest(
            @NotNull UUID fromPersonId,
            @NotNull UUID toPersonId,
            @NotNull @Min(1) @Max(Money.MAX_MINOR) Long amountMinor,
            @NotNull String date) {
    }

    public record SettlementDto(UUID id, UUID fromPersonId, UUID toPersonId, long amountMinor, LocalDate date) {
    }

    public record SettlementPage(
            List<SettlementDto> items, @JsonInclude(JsonInclude.Include.ALWAYS) String nextBefore) {
    }

    public record MemberBalanceDto(UUID personId, long netMinor) {
    }

    /** {@code fromPersonId} pays {@code toPersonId}. */
    public record TransferDto(UUID fromPersonId, UUID toPersonId, long amountMinor) {
    }

    public record GroupBalancesDto(
            String currency, List<MemberBalanceDto> balances, List<TransferDto> simplified, List<TransferDto> original) {
    }

    public enum ActivityType {
        EXPENSE, PAYMENT
    }

    public record PersonRef(UUID personId, String name) {
    }

    public record ActivityItem(
            ActivityType type, UUID id, UUID groupId, String groupName, String currency,
            @JsonInclude(JsonInclude.Include.ALWAYS) String description,
            long amountMinor, PersonRef paidBy,
            @JsonInclude(JsonInclude.Include.ALWAYS) PersonRef to,
            LocalDate date, Instant createdAt,
            @JsonInclude(JsonInclude.Include.ALWAYS) Long myPositionMinor) {
    }

    public record ActivityPage(
            List<ActivityItem> items, @JsonInclude(JsonInclude.Include.ALWAYS) String nextBefore) {
    }
}
