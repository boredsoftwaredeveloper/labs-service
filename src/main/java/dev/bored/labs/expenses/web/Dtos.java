package dev.bored.labs.expenses.web;

import dev.bored.labs.expenses.domain.AppUser;
import dev.bored.labs.expenses.domain.Expense;
import dev.bored.labs.expenses.domain.ExpenseSplit;
import dev.bored.labs.expenses.domain.SplitType;
import dev.bored.labs.expenses.logic.Money;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/** Request and response shapes of the HTTP API. Amounts are decimals in the group's currency. */
public final class Dtos {

    private Dtos() {}

    // ---- responses ----------------------------------------------------------------------------------

    public record UserDto(Long id, String email, String displayName, boolean registered) {}

    /** The signed-in person: like UserDto plus the things only they should see. */
    public record MeDto(Long id, String email, String displayName, boolean registered, String defaultCurrency) {}

    /** What you and one other person owe each other in one group. Positive: they owe you. */
    public record FriendGroupDto(Long groupId, String groupName, String currency, BigDecimal net) {}

    public record FriendBalanceDto(String currency, BigDecimal net) {}

    /** Someone you share at least one group with, and where you stand with them. Positive net: they owe you. */
    public record FriendDto(UserDto user, List<FriendBalanceDto> balances, List<FriendGroupDto> groups) {}

    /**
     * One line of the cross-group feed. type is EXPENSE or PAYMENT. For an expense, paidBy paid and myPosition is what it
     * means for you (positive you lent, negative you owe, null not involved). For a payment, paidBy paid {@code to}.
     */
    public record ActivityDto(String type, Long id, Long groupId, String groupName, String currency, String description,
                              BigDecimal amount, UserDto actor, UserDto paidBy, UserDto to, LocalDate date,
                              java.time.Instant createdAt, BigDecimal myPosition) {}

    public record GroupSummaryDto(Long id, String name, String currency, int memberCount, BigDecimal myBalance) {}

    public record GroupDetailDto(Long id, String name, String currency, List<UserDto> members, UserDto createdBy) {}

    public record SplitDto(UserDto user, BigDecimal owed) {}

    public record ExpenseDto(Long id, String description, BigDecimal amount, UserDto paidBy, UserDto createdBy,
                             SplitType splitType, LocalDate date, List<SplitDto> splits) {}

    public record SettlementDto(Long id, UserDto from, UserDto to, BigDecimal amount, LocalDate date) {}

    public record BalanceDto(UserDto user, BigDecimal net) {}

    public record TransferDto(UserDto from, UserDto to, BigDecimal amount) {}

    public record BalancesDto(String currency, List<BalanceDto> balances,
                              List<TransferDto> simplified, List<TransferDto> original) {}

    // ---- requests -----------------------------------------------------------------------------------

    public record CreateGroupRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(min = 3, max = 3) String currency,
            @Size(max = 100) List<@NotBlank @Email String> memberEmails) {}

    /** Both fields optional; omitted means unchanged. A blank displayName goes back to the name your portal sends. */
    public record UpdateMeRequest(@Size(max = 200) String displayName, @Size(min = 3, max = 3) String defaultCurrency) {}

    /** Both optional. The currency can only change while the group has no expenses or payments. */
    public record UpdateGroupRequest(@Size(max = 100) String name, @Size(min = 3, max = 3) String currency) {}

    public record AddMemberRequest(@NotBlank @Email @Size(max = 320) String email) {}

    /** value: EQUAL ignores it; EXACT is an amount; PERCENT a percentage; SHARES a share count. */
    public record SplitInput(@NotBlank @Email String email, BigDecimal value) {}

    public record CreateExpenseRequest(
            @NotBlank @Size(max = 200) String description,
            @NotNull @Positive BigDecimal amount,
            @NotBlank @Email String paidByEmail,
            @NotNull SplitType splitType,
            LocalDate date,
            @NotEmpty @Size(max = 100) List<@Valid @NotNull SplitInput> splits) {}

    public record CreateSettlementRequest(
            @NotBlank @Email String fromEmail,
            @NotBlank @Email String toEmail,
            @NotNull @Positive BigDecimal amount,
            LocalDate date) {}

    // ---- mapping helpers ----------------------------------------------------------------------------

    public static UserDto user(AppUser u) {
        return new UserDto(u.getId(), u.getEmail(), u.getDisplayName(), u.isRegistered());
    }

    public static final Comparator<AppUser> BY_NAME = Comparator
            .comparing((AppUser u) -> (u.getDisplayName() == null || u.getDisplayName().isBlank() ? u.getEmail() : u.getDisplayName())
                    .toLowerCase())
            .thenComparing(AppUser::getId);

    public static MeDto me(AppUser u) {
        return new MeDto(u.getId(), u.getEmail(), u.getDisplayName(), u.isRegistered(), u.getDefaultCurrency());
    }

    public static ExpenseDto expense(Expense e, String currency) {
        List<SplitDto> splits = e.getSplits().stream()
                .sorted(Comparator.comparing(ExpenseSplit::getUser, BY_NAME))
                .map(s -> new SplitDto(user(s.getUser()), Money.fromMinor(s.getOwedMinor(), currency)))
                .toList();
        return new ExpenseDto(e.getId(), e.getDescription(), Money.fromMinor(e.getAmountMinor(), currency),
                user(e.getPaidBy()), user(e.getCreatedBy()), e.getSplitType(), e.getExpenseDate(), splits);
    }
}
