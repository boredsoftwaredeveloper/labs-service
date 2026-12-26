package dev.bored.labs.expenses.web;

import dev.bored.labs.expenses.domain.SplitType;
import dev.bored.labs.expenses.logic.Money;
import dev.bored.labs.expenses.web.Dtos.CurrencyNet;
import dev.bored.labs.expenses.web.Dtos.CurrencyTotal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * The request and response shapes of the two anonymous guest calculators of the contract
 * ({@code docs/api/hisab-barabar-v1.openapi.yaml}). A guest has no ids: people and groups are named by a {@code ref}
 * the client chooses. The shape is checked here; the counts, which the guest limits bound, and the rules between the
 * parts are checked by the service, with sentences that never repeat what was sent.
 */
public final class GuestDtos {

    /** The contract's Ref: a label of 1 to 40 characters from {@code A-Za-z0-9_-}. */
    public static final String REF = "[A-Za-z0-9_-]{1,40}";

    private static final String REF_MESSAGE = "must be 1 to 40 letters, digits, underscores or hyphens";
    private static final String CURRENCY = "[A-Z]{3}";
    private static final String CURRENCY_MESSAGE = "must be a three-letter upper-case currency code";

    private GuestDtos() {
    }

    public record GuestSplitInput(
            @NotNull @Pattern(regexp = REF, message = REF_MESSAGE) String ref,
            @Min(0) @Max(Money.MAX_MINOR) Long value) {
    }

    public record GuestSplitRequest(
            @NotNull @Pattern(regexp = CURRENCY, message = CURRENCY_MESSAGE) String currency,
            @NotNull @Min(1) @Max(Money.MAX_MINOR) Long amountMinor,
            @NotNull SplitType splitType,
            @NotNull @Size(min = 1) List<@NotNull @Valid GuestSplitInput> splits) {
    }

    /** What a person owes: in the answer of the split, and in the expenses of a ledger to compute. */
    public record GuestOwed(
            @NotNull @Pattern(regexp = REF, message = REF_MESSAGE) String ref,
            @NotNull @Min(0) @Max(Money.MAX_MINOR) Long owedMinor) {
    }

    public record GuestSplitResponse(List<GuestOwed> owed) {
    }

    public record GuestPerson(@NotNull @Pattern(regexp = REF, message = REF_MESSAGE) String ref) {
    }

    public record GuestExpense(
            @NotNull @Pattern(regexp = REF, message = REF_MESSAGE) String paidByRef,
            @NotNull @Min(1) @Max(Money.MAX_MINOR) Long amountMinor,
            @NotNull @Size(min = 1) List<@NotNull @Valid GuestOwed> splits) {
    }

    /** {@code fromRef} paid {@code toRef}. */
    public record GuestSettlement(
            @NotNull @Pattern(regexp = REF, message = REF_MESSAGE) String fromRef,
            @NotNull @Pattern(regexp = REF, message = REF_MESSAGE) String toRef,
            @NotNull @Min(1) @Max(Money.MAX_MINOR) Long amountMinor) {
    }

    public record GuestGroup(
            @NotNull @Pattern(regexp = REF, message = REF_MESSAGE) String ref,
            @NotNull @Pattern(regexp = CURRENCY, message = CURRENCY_MESSAGE) String currency,
            @NotNull List<@NotNull @Pattern(regexp = REF, message = REF_MESSAGE) String> memberRefs,
            @NotNull List<@NotNull @Valid GuestExpense> expenses,
            @NotNull List<@NotNull @Valid GuestSettlement> settlements) {
    }

    public record GuestComputeRequest(
            @NotNull @Pattern(regexp = REF, message = REF_MESSAGE) String selfRef,
            @NotNull List<@NotNull @Valid GuestPerson> people,
            @NotNull List<@NotNull @Valid GuestGroup> groups) {
    }

    public record GuestMemberBalance(String ref, long netMinor) {
    }

    /** {@code fromRef} pays {@code toRef}. */
    public record GuestTransfer(String fromRef, String toRef, long amountMinor) {
    }

    public record GuestGroupResult(
            String ref, List<GuestMemberBalance> balances, List<GuestTransfer> simplified, List<GuestTransfer> original) {
    }

    public record GuestPersonResult(String ref, List<CurrencyNet> byCurrency) {
    }

    public record GuestComputeResponse(
            List<GuestGroupResult> groups, List<GuestPersonResult> people, List<CurrencyTotal> totals) {
    }
}
