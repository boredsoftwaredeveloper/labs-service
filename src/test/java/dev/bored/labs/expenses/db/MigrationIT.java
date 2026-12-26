package dev.bored.labs.expenses.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** What the database enforces by itself, whatever the application does: the rules of migration V20261225.2. */
class MigrationIT extends AbstractIntegrationTest {

    private static final List<String> TABLES = List.of(
            "ledger_owner", "person", "expense_group", "group_member", "expense", "expense_split", "settlement");

    private static void assertRejected(ThrowingCallable call, String constraint) {
        assertThatThrownBy(call)
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM expenses." + table).query(Long.class).single();
    }

    /** The net of every member who has any activity in the group, by internal person id. */
    private Map<Long, Long> nets(UUID sub, long group) {
        Map<Long, Long> nets = new HashMap<>();
        jdbc.sql("SELECT person_id, net_minor FROM expenses.member_net WHERE owner_sub = :sub AND group_id = :group")
                .param("sub", sub).param("group", group)
                .query((rs, row) -> nets.put(rs.getLong("person_id"), rs.getLong("net_minor"))).list();
        return nets;
    }

    @Test
    void theMigrationIsAppliedAndTheOldModelIsGone() {
        assertThat(jdbc.sql("SELECT success FROM flyway_schema_history_labs WHERE version = '20261225.2'")
                .query(Boolean.class).single()).isTrue();
        assertThat(jdbc.sql("SELECT count(*) FROM pg_tables WHERE schemaname = 'expenses' AND tablename = 'app_user'")
                .query(Integer.class).single()).isZero();
    }

    @Test
    void everyTableHasRowLevelSecurityOnAndNoPolicyOpensIt() {
        List<String> secured = jdbc.sql("""
                SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname = 'expenses' AND c.relkind = 'r' AND c.relrowsecurity""")
                .query(String.class).list();

        assertThat(secured).containsExactlyInAnyOrderElementsOf(TABLES);
        assertThat(jdbc.sql("SELECT count(*) FROM pg_policies WHERE schemaname = 'expenses'")
                .query(Integer.class).single()).isZero();
    }

    @Test
    void nothingIsGrantedToPublicAndTheViewRunsWithTheCallersRights() {
        Integer grantsToPublic = jdbc.sql("""
                SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace,
                     LATERAL aclexplode(c.relacl) acl
                WHERE n.nspname = 'expenses' AND acl.grantee = 0""")
                .query(Integer.class).single();
        String viewOptions = jdbc.sql("SELECT reloptions::text FROM pg_class WHERE oid = 'expenses.member_net'::regclass")
                .query(String.class).single();

        assertThat(grantsToPublic).isZero();
        assertThat(viewOptions).contains("security_invoker=true");
    }

    @Test
    void aMemberCannotPointAtAnotherOwnersPersonOrGroup() {
        UUID a = fx.owner();
        UUID b = fx.owner();
        long personA = fx.person(a, "Asha");
        long groupA = fx.group(a, "Goa trip", "INR");
        long personB = fx.person(b, "Ben");
        long groupB = fx.group(b, "Flat", "INR");

        assertRejected(() -> fx.member(b, groupB, personA), "fk_member_person");
        assertRejected(() -> fx.member(b, groupA, personB), "fk_member_group");
        fx.member(a, groupA, personA);
        assertThat(count("group_member")).isEqualTo(1);
    }

    @Test
    void anExpenseNeedsAGroupOfItsOwnerAndAPayerWhoIsAMember() {
        UUID a = fx.owner();
        UUID b = fx.owner();
        long member = fx.person(a, "Asha");
        long outsider = fx.person(a, "Ben");
        long group = fx.group(a, "Goa trip", "INR");
        fx.member(a, group, member);

        assertRejected(() -> fx.expense(b, group, member, 100), "fk_expense_group");
        assertRejected(() -> fx.expense(a, group, outsider, 100), "fk_expense_payer");
        fx.expense(a, group, member, 100);
    }

    @Test
    void aSplitNeedsItsExpenseAndAMemberOfTheSameGroup() {
        UUID a = fx.owner();
        UUID b = fx.owner();
        long member = fx.person(a, "Asha");
        long outsider = fx.person(a, "Ben");
        long group = fx.group(a, "Goa trip", "INR");
        fx.member(a, group, member);
        long expense = fx.expense(a, group, member, 100);

        assertRejected(() -> fx.split(b, group, expense, member, 100), "fk_split_expense");
        assertRejected(() -> fx.split(a, group, expense, outsider, 100), "fk_split_member");
        fx.split(a, group, expense, member, 100);
    }

    @Test
    void aSettlementNeedsBothPartiesToBeMembersOfItsOwnersGroup() {
        UUID a = fx.owner();
        UUID b = fx.owner();
        long asha = fx.person(a, "Asha");
        long ben = fx.person(a, "Ben");
        long outsider = fx.person(a, "Chen");
        long group = fx.group(a, "Goa trip", "INR");
        fx.member(a, group, asha);
        fx.member(a, group, ben);

        assertRejected(() -> fx.settlement(b, group, asha, ben, 100), "fk_settlement_group");
        assertRejected(() -> fx.settlement(a, group, outsider, ben, 100), "fk_settlement_from");
        assertRejected(() -> fx.settlement(a, group, asha, outsider, 100), "fk_settlement_to");
        fx.settlement(a, group, asha, ben, 100);
    }

    @Test
    void checkConstraintsRejectBlankNamesBadCurrenciesAndAmountsOutOfRange() {
        UUID a = fx.owner();
        long asha = fx.person(a, "Asha");
        long ben = fx.person(a, "Ben");
        long group = fx.group(a, "Goa trip", "INR");
        fx.member(a, group, asha);
        fx.member(a, group, ben);
        long expense = fx.expense(a, group, asha, 100);

        assertRejected(() -> fx.person(a, "   "), "ck_person_name");
        assertRejected(() -> fx.group(a, " ", "INR"), "ck_group_name");
        assertRejected(() -> fx.group(a, "Flat", "inr"), "ck_group_currency");
        assertRejected(() -> jdbc.sql("UPDATE expenses.ledger_owner SET default_currency = 'inr' WHERE owner_sub = :sub")
                .param("sub", a).update(), "ck_ledger_owner_currency");
        assertRejected(() -> fx.expense(a, group, asha, 0), "ck_expense_amount");
        assertRejected(() -> fx.expense(a, group, asha, 100_000_000_001L), "ck_expense_amount");
        assertRejected(() -> jdbc.sql("UPDATE expenses.expense SET split_type = 'ODD' WHERE id = :id")
                .param("id", expense).update(), "ck_expense_split_type");
        assertRejected(() -> fx.split(a, group, expense, asha, -1), "ck_split_owed");
        assertRejected(() -> fx.settlement(a, group, asha, asha, 100), "ck_settlement_distinct");
        assertRejected(() -> fx.settlement(a, group, asha, ben, 0), "ck_settlement_amount");

        fx.expense(a, group, asha, 100_000_000_000L);
    }

    @Test
    void anOwnerHasAtMostOneOwnPerson() {
        UUID a = fx.owner();
        UUID b = fx.owner();
        fx.self(a, "Asha");
        fx.self(b, "Bea");

        assertRejected(() -> fx.self(a, "Again"), "ux_person_one_self");
        fx.person(a, "Ben");
    }

    @Test
    void aPersonInAGroupCannotBeDeletedUntilTheyLeaveIt() {
        UUID a = fx.owner();
        long asha = fx.person(a, "Asha");
        long group = fx.group(a, "Goa trip", "INR");
        fx.member(a, group, asha);

        assertRejected(() -> jdbc.sql("DELETE FROM expenses.person WHERE id = :id").param("id", asha).update(),
                "fk_member_person");

        jdbc.sql("DELETE FROM expenses.group_member WHERE person_id = :id").param("id", asha).update();
        assertThat(jdbc.sql("DELETE FROM expenses.person WHERE id = :id").param("id", asha).update()).isEqualTo(1);
    }

    @Test
    void deletingAGroupDeletesWhatIsInItButNotThePeople() {
        UUID a = fx.owner();
        long asha = fx.person(a, "Asha");
        long ben = fx.person(a, "Ben");
        long group = fx.group(a, "Goa trip", "INR");
        long other = fx.group(a, "Flat", "INR");
        fx.member(a, group, asha);
        fx.member(a, group, ben);
        fx.member(a, other, asha);
        fx.split(a, group, fx.expense(a, group, asha, 100), ben, 100);
        fx.settlement(a, group, ben, asha, 100);

        assertThat(jdbc.sql("DELETE FROM expenses.expense_group WHERE id = :id").param("id", group).update()).isEqualTo(1);

        assertThat(count("expense")).isZero();
        assertThat(count("expense_split")).isZero();
        assertThat(count("settlement")).isZero();
        assertThat(count("group_member")).isEqualTo(1);
        assertThat(count("person")).isEqualTo(2);
    }

    @Test
    void deletingAnOwnerDeletesEverythingItHasAndNothingOfAnotherOwner() {
        UUID a = fx.owner();
        UUID b = fx.owner();
        for (UUID sub : List.of(a, b)) {
            long asha = fx.person(sub, "Asha");
            long ben = fx.person(sub, "Ben");
            long group = fx.group(sub, "Goa trip", "INR");
            fx.member(sub, group, asha);
            fx.member(sub, group, ben);
            fx.split(sub, group, fx.expense(sub, group, asha, 100), ben, 100);
            fx.settlement(sub, group, ben, asha, 100);
        }

        assertThat(jdbc.sql("DELETE FROM expenses.ledger_owner WHERE owner_sub = :sub").param("sub", a).update())
                .isEqualTo(1);

        for (String table : TABLES) {
            assertThat(jdbc.sql("SELECT count(*) FROM expenses." + table + " WHERE owner_sub = :sub")
                    .param("sub", a).query(Long.class).single()).as(table).isZero();
        }
        assertThat(count("person")).isEqualTo(2);
        assertThat(count("expense_split")).isEqualTo(1);
    }

    @Test
    void theViewNetsExpensesSplitsAndSettlementsPerMember() {
        UUID a = fx.owner();
        UUID b = fx.owner();
        long asha = fx.person(a, "Asha");
        long ben = fx.person(a, "Ben");
        long chen = fx.person(a, "Chen");
        long dan = fx.person(a, "Dan");
        long group = fx.group(a, "Goa trip", "INR");
        for (long person : List.of(asha, ben, chen, dan)) {
            fx.member(a, group, person);
        }
        long dinner = fx.expense(a, group, asha, 10_001);
        fx.split(a, group, dinner, asha, 3_334);
        fx.split(a, group, dinner, ben, 3_334);
        fx.split(a, group, dinner, chen, 3_333);
        long scooter = fx.expense(a, group, ben, 1_000);
        fx.split(a, group, scooter, asha, 1_000);
        fx.split(a, group, scooter, ben, 0);
        fx.split(a, group, scooter, chen, 0);
        long otherGroup = fx.group(b, "Flat", "USD");
        long bea = fx.person(b, "Bea");
        fx.member(b, otherGroup, bea);
        fx.expense(b, otherGroup, bea, 777);

        Map<Long, Long> before = nets(a, group);
        assertThat(before).containsOnly(Map.entry(asha, 5_667L), Map.entry(ben, -2_334L), Map.entry(chen, -3_333L));
        assertThat(before.values().stream().mapToLong(Long::longValue).sum()).isZero();

        fx.settlement(a, group, chen, asha, 3_333);

        Map<Long, Long> after = nets(a, group);
        assertThat(after).containsOnly(Map.entry(asha, 2_334L), Map.entry(ben, -2_334L), Map.entry(chen, 0L));
        assertThat(nets(b, otherGroup)).containsOnly(Map.entry(bea, 777L));
        assertThat(nets(b, group)).isEmpty();
    }

    /** A group of one account with two members and one expense of 100 that both share. */
    private record Shared(UUID sub, long group, long expense, long asha, long ben) {
    }

    private Shared shared() {
        UUID sub = fx.owner();
        long asha = fx.person(sub, "Asha");
        long ben = fx.person(sub, "Ben");
        long group = fx.group(sub, "Goa trip", "INR");
        fx.member(sub, group, asha);
        fx.member(sub, group, ben);
        return new Shared(sub, group, fx.expense(sub, group, asha, 100), asha, ben);
    }

    private void setSplit(Shared shared, String column, Object value) {
        jdbc.sql("UPDATE expenses.expense_split SET " + column + " = :value WHERE expense_id = :expense AND person_id = :person")
                .param("value", value).param("expense", shared.expense()).param("person", shared.asha()).update();
    }

    @Test
    void theSplitValueAndPositionMigrationIsApplied() {
        assertThat(jdbc.sql("SELECT success FROM flyway_schema_history_labs WHERE version = '20261225.3'")
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void theIdsOfPeopleGroupsExpensesAndPaymentsComeFromSequencesThatStepByFifty() {
        assertThat(jdbc.sql("SELECT sequencename || ':' || increment_by FROM pg_sequences WHERE schemaname = 'expenses' ORDER BY 1")
                .query(String.class).list())
                .containsExactly("expense_group_id_seq:50", "expense_id_seq:50", "person_id_seq:50", "settlement_id_seq:50");

        UUID sub = fx.owner();
        long first = fx.person(sub, "Asha");
        long second = fx.person(sub, "Ben");

        assertThat(second - first).as("a row inserted without an id takes it from the sequence").isEqualTo(50);
    }

    @Test
    void aSplitInsertedWithoutThemHasNoValueAndPositionZero() {
        Shared shared = shared();

        jdbc.sql("""
                INSERT INTO expenses.expense_split (owner_sub, group_id, expense_id, person_id, owed_minor)
                VALUES (:sub, :group, :expense, :person, 50)""")
                .param("sub", shared.sub()).param("group", shared.group()).param("expense", shared.expense())
                .param("person", shared.asha()).update();

        assertThat(jdbc.sql("SELECT split_value IS NULL FROM expenses.expense_split WHERE expense_id = :expense")
                .param("expense", shared.expense()).query(Boolean.class).single()).isTrue();
        assertThat(jdbc.sql("SELECT position FROM expenses.expense_split WHERE expense_id = :expense")
                .param("expense", shared.expense()).query(Integer.class).single()).isZero();
    }

    /** What a split row holds besides the amount. */
    private record SplitRow(long person, Long value, int position) {
    }

    @Test
    void aSplitKeepsTheValueAndThePositionItWasGiven() {
        Shared shared = shared();

        fx.split(shared.sub(), shared.group(), shared.expense(), shared.asha(), 30, 3_000L, 2);
        fx.split(shared.sub(), shared.group(), shared.expense(), shared.ben(), 70, null, 29);

        assertThat(jdbc.sql("SELECT person_id, split_value, position FROM expenses.expense_split WHERE expense_id = :expense ORDER BY person_id")
                .param("expense", shared.expense())
                .query((rs, row) -> new SplitRow(rs.getLong("person_id"), rs.getObject("split_value", Long.class), rs.getInt("position")))
                .list())
                .containsExactly(new SplitRow(shared.asha(), 3_000L, 2), new SplitRow(shared.ben(), null, 29));
    }

    @Test
    void theSplitValueIsNullOrFromZeroToTheLargestAmount() {
        Shared shared = shared();
        fx.split(shared.sub(), shared.group(), shared.expense(), shared.asha(), 100);

        assertRejected(() -> setSplit(shared, "split_value", -1), "ck_split_value");
        assertRejected(() -> setSplit(shared, "split_value", 100_000_000_001L), "ck_split_value");
        setSplit(shared, "split_value", 0);
        setSplit(shared, "split_value", 100_000_000_000L);
        setSplit(shared, "split_value", null);
    }

    @Test
    void thePositionIsFromZeroToTwentyNine() {
        Shared shared = shared();
        fx.split(shared.sub(), shared.group(), shared.expense(), shared.asha(), 100);

        assertRejected(() -> setSplit(shared, "position", -1), "ck_split_position");
        assertRejected(() -> setSplit(shared, "position", 30), "ck_split_position");
        setSplit(shared, "position", 0);
        setSplit(shared, "position", 29);
    }
}
