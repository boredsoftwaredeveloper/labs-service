package dev.bored.labs.expenses.limits;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The count and size limits of the ledger. The defaults are the contract's {@code x-limits}; the account limits are
 * enforced under the account's ledger lock, so two requests cannot both slip past one.
 *
 * @param people              people an account can hold, its own record included
 * @param groups              groups an account can hold
 * @param membersPerGroup     members of one group
 * @param expensesPerOwner    expenses an account can hold, across its groups
 * @param expensesPerGroup    expenses one group can hold
 * @param settlementsPerOwner payments an account can hold, across its groups
 * @param maxBodyBytes        size of a request body
 * @param maxImportBodyBytes  size of the body of an import, which carries a whole ledger
 * @param guest               what the anonymous calculators accept
 */
@ConfigurationProperties("labs.expenses.limits")
public record Limits(
        @DefaultValue("200") int people,
        @DefaultValue("50") int groups,
        @DefaultValue("30") int membersPerGroup,
        @DefaultValue("5000") int expensesPerOwner,
        @DefaultValue("1000") int expensesPerGroup,
        @DefaultValue("2000") int settlementsPerOwner,
        @DefaultValue("16384") int maxBodyBytes,
        @DefaultValue("131072") int maxImportBodyBytes,
        @DefaultValue Guest guest) {

    /**
     * The limits of the anonymous guest calculators, which keep nothing: they bound the work of one call.
     *
     * @param maxBodyBytes    size of a request body
     * @param people          people of a ledger
     * @param groups          groups of a ledger
     * @param membersPerGroup members of one group, and people in one split
     * @param expenses        expenses of the whole ledger
     * @param settlements     payments of the whole ledger
     */
    public record Guest(
            @DefaultValue("131072") int maxBodyBytes,
            @DefaultValue("15") int people,
            @DefaultValue("5") int groups,
            @DefaultValue("15") int membersPerGroup,
            @DefaultValue("150") int expenses,
            @DefaultValue("75") int settlements) {
    }
}
