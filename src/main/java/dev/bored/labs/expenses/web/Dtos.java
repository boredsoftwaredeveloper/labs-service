package dev.bored.labs.expenses.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.hibernate.validator.constraints.UniqueElements;

/**
 * The request and response shapes of the contract ({@code docs/api/hisab-barabar-v1.openapi.yaml}). The mapper leaves
 * null properties out, so the two the contract requires even when null are marked to be written anyway.
 */
public final class Dtos {

    /** The contract's PlainText: at least one character that is not white space, and no control characters. */
    public static final String PLAIN_TEXT = "(?U)^(?=.*\\S)\\P{Cc}+$";

    public static final String PLAIN_TEXT_MESSAGE = "must not be blank or contain control characters";

    private Dtos() {
    }

    public record MeDto(
            UUID selfPersonId,
            String label,
            @JsonInclude(JsonInclude.Include.ALWAYS) String defaultCurrency) {
    }

    public record MeUpdateRequest(
            @NotNull @Size(min = 1, max = 60) @Pattern(regexp = PLAIN_TEXT, message = PLAIN_TEXT_MESSAGE) String label,
            @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be a three-letter upper-case currency code")
            String defaultCurrency) {
    }

    public record PersonDto(UUID id, String name, String emailMasked, @JsonProperty("isSelf") boolean isSelf) {
    }

    public record PersonPage(List<PersonDto> items, @JsonInclude(JsonInclude.Include.ALWAYS) String nextBefore) {
    }

    public record CurrencyNet(String currency, long netMinor) {
    }

    public record PersonBalance(UUID personId, List<CurrencyNet> byCurrency) {
    }

    public record PeopleBalancesDto(List<PersonBalance> people) {
    }

    public record MemberDto(UUID personId, String name) {
    }

    public record GroupSummaryDto(UUID id, String name, String currency, int memberCount, long myBalanceMinor) {
    }

    public record GroupDetailDto(
            UUID id, String name, String currency, int memberCount, long myBalanceMinor, long version,
            List<MemberDto> members) {
    }

    public record GroupPage(List<GroupSummaryDto> items, @JsonInclude(JsonInclude.Include.ALWAYS) String nextBefore) {
    }

    public record GroupCreateRequest(
            @NotNull @Size(min = 1, max = 60) @Pattern(regexp = PLAIN_TEXT, message = PLAIN_TEXT_MESSAGE) String name,
            @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be a three-letter upper-case currency code")
            String currency,
            @Size(max = 29, message = "must list at most 29 people") @UniqueElements(message = "must list each person once")
            List<@NotNull UUID> memberIds) {
    }

    public record GroupUpdateRequest(
            @NotNull @Size(min = 1, max = 60) @Pattern(regexp = PLAIN_TEXT, message = PLAIN_TEXT_MESSAGE) String name,
            @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be a three-letter upper-case currency code")
            String currency,
            @NotNull @PositiveOrZero Long version) {
    }

    public record CurrencyTotal(String currency, long owedToMeMinor, long iOweMinor) {
    }

    public record OverviewDto(MeDto me, List<GroupSummaryDto> groups, List<CurrencyTotal> totals) {
    }
}
