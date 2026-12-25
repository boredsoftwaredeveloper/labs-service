package dev.bored.labs.expenses.limits;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The count and size limits of the signed-in ledger. The defaults are the contract's {@code x-limits}; the account
 * limits are enforced under the account's ledger lock, so two requests cannot both slip past one.
 *
 * @param people          people an account can hold, its own record included
 * @param groups          groups an account can hold
 * @param membersPerGroup members of one group
 * @param maxBodyBytes    size of a request body
 */
@ConfigurationProperties("labs.expenses.limits")
public record Limits(
        @DefaultValue("200") int people,
        @DefaultValue("50") int groups,
        @DefaultValue("30") int membersPerGroup,
        @DefaultValue("16384") int maxBodyBytes) {
}
