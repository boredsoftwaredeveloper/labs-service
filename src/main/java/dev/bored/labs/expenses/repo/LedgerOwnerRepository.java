package dev.bored.labs.expenses.repo;

import dev.bored.labs.expenses.domain.LedgerOwner;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The repositories of this feature extend {@link Repository} and declare only what they use: there is no unscoped
 * {@code findAll} or {@code findById}, and every query method takes the owner. A query written by hand is JPQL, reads
 * only, and filters by {@code ownerSub = :ownerSub}.
 */
public interface LedgerOwnerRepository extends Repository<LedgerOwner, UUID> {

    /**
     * The owner's profile.
     *
     * @param selfPersonId    the public id of the owner's own person record
     * @param label           the name of that record
     * @param defaultCurrency the preferred currency, or null until one is chosen
     */
    record MeRow(UUID selfPersonId, String label, String defaultCurrency) {
    }

    /**
     * Locks the account's row ({@code SELECT ... FOR UPDATE}), which serialises the writes of one account. An empty
     * result means the ledger has not been created yet.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LedgerOwner> findWithLockByOwnerSub(UUID ownerSub);

    /** The profile, or empty while the account has no ledger yet. */
    @Query("""
            select new dev.bored.labs.expenses.repo.LedgerOwnerRepository$MeRow(p.publicId, p.name, o.defaultCurrency)
            from LedgerOwner o join Person p on p.ownerSub = o.ownerSub and p.self = true
            where o.ownerSub = :ownerSub""")
    Optional<MeRow> findMe(@Param("ownerSub") UUID ownerSub);

    /**
     * How much the account holds, for the limits.
     *
     * @param accountExpenses    the expenses of the whole account
     * @param groupExpenses      the expenses of one group
     * @param accountSettlements the payments of the whole account
     */
    record Counts(long accountExpenses, long groupExpenses, long accountSettlements) {
    }

    /** The counts, read in one statement; the account's ledger has to exist. */
    @Query("""
            select new dev.bored.labs.expenses.repo.LedgerOwnerRepository$Counts(
                (select count(e) from Expense e where e.ownerSub = :ownerSub),
                (select count(x) from Expense x where x.ownerSub = :ownerSub and x.groupId = :groupId),
                (select count(s) from Settlement s where s.ownerSub = :ownerSub))
            from LedgerOwner o where o.ownerSub = :ownerSub""")
    Counts countExpensesAndSettlements(@Param("ownerSub") UUID ownerSub, @Param("groupId") Long groupId);

    /**
     * Everything the account holds, for the limits of an import.
     *
     * @param selfId the internal id of the owner's own person
     */
    record Holdings(long selfId, long people, long groups, long expenses, long settlements) {
    }

    /** The owner's own person and the counts, read in one statement; the account's ledger has to exist. */
    @Query("""
            select new dev.bored.labs.expenses.repo.LedgerOwnerRepository$Holdings(
                (select me.id from Person me where me.ownerSub = :ownerSub and me.self = true),
                (select count(p) from Person p where p.ownerSub = :ownerSub),
                (select count(g) from ExpenseGroup g where g.ownerSub = :ownerSub),
                (select count(e) from Expense e where e.ownerSub = :ownerSub),
                (select count(s) from Settlement s where s.ownerSub = :ownerSub))
            from LedgerOwner o where o.ownerSub = :ownerSub""")
    Holdings findHoldings(@Param("ownerSub") UUID ownerSub);

    <S extends LedgerOwner> S saveAndFlush(S owner);

    /** Everything the account owns goes with it: the database removes the rest. */
    void delete(LedgerOwner owner);
}
