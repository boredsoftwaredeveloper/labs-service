package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Bodies.equally;
import static dev.bored.labs.support.Bodies.expense;
import static dev.bored.labs.support.Bodies.settlement;
import static dev.bored.labs.support.Bodies.split;
import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** The expenses and payments of all groups in one list: order, paging, what each means for the owner, whose they are. */
class ActivityIT extends AbstractIntegrationTest {

    private UUID sub;
    private UUID asha;
    private UUID ben;
    private UUID chen;
    private UUID goa;

    @BeforeEach
    void aGroupOfThree() throws Exception {
        sub = UUID.randomUUID();
        asha = selfPerson(sub);
        ben = createPerson(sub, "Ben");
        chen = createPerson(sub, "Chen");
        goa = createGroup(sub, "Goa trip", "INR", ben, chen);
    }

    private ResultActions feed(UUID account, String query) throws Exception {
        return mvc.perform(get(API + "/activity" + query).with(as(account)));
    }

    private JsonNode items(UUID account, String query) throws Exception {
        return json(feed(account, query).andExpect(status().isOk())).get("items");
    }

    private static String id(JsonNode created) {
        return created.get("id").asText();
    }

    /** The ids of every page, followed from the first to the last. */
    private List<String> walk(UUID account, int pageSize) throws Exception {
        List<String> ids = new ArrayList<>();
        String before = null;
        do {
            JsonNode page = json(feed(account, "?limit=" + pageSize + (before == null ? "" : "&before=" + before))
                    .andExpect(status().isOk()));
            assertThat(page.get("items").size()).isLessThanOrEqualTo(pageSize);
            page.get("items").forEach(item -> ids.add(item.get("id").asText()));
            before = page.get("nextBefore").isNull() ? null : page.get("nextBefore").asText();
        } while (before != null);
        return ids;
    }

    @Test
    void theFeedMixesTheExpensesAndPaymentsOfAllGroupsNewestFirstAndSaysWhatEachMeansForTheOwner() throws Exception {
        UUID flat = createGroup(sub, "Flat", "USD", ben);
        String dinner = id(addExpense(sub, goa, expense("Dinner", 10_001, asha, "EQUAL", "2026-12-22", equally(asha, ben, chen))));
        String cottage = id(addExpense(sub, goa, expense("Cottage", 12_000, ben, "EXACT", "2026-12-23",
                split(asha, 7_000L), split(ben, 3_000L), split(chen, 2_000L))));
        String fuel = id(addExpense(sub, goa, expense("Fuel", 9_999, chen, "PERCENT", "2026-12-23",
                split(asha, 3_334L), split(ben, 3_333L), split(chen, 3_333L))));
        String scooter = id(addExpense(sub, goa, expense("Scooter", 10_000, asha, "SHARES", "2026-12-24",
                split(asha, 1L), split(ben, 2L), split(chen, 4L))));
        String chenPays = id(addSettlement(sub, goa, settlement(chen, asha, 4_381, "2026-12-25")));
        String rent = id(addExpense(sub, flat, expense("Rent", 3_000, ben, "EQUAL", "2026-12-23", equally(asha, ben))));
        String ashaPays = id(addSettlement(sub, flat, settlement(asha, ben, 700, "2026-12-24")));

        JsonNode all = items(sub, "");

        List<String> order = new ArrayList<>();
        all.forEach(item -> order.add(item.get("id").asText()));
        assertThat(order).as("by date, and by creation within a date")
                .containsExactly(chenPays, ashaPays, scooter, rent, fuel, cottage, dinner);
        JsonNode payment = all.get(0);
        assertThat(payment.fieldNames()).toIterable().containsExactly("type", "id", "groupId", "groupName", "currency",
                "description", "amountMinor", "paidBy", "to", "date", "createdAt", "myPositionMinor");
        assertThat(payment.get("type").asText()).isEqualTo("PAYMENT");
        assertThat(payment.get("groupName").asText()).isEqualTo("Goa trip");
        assertThat(payment.get("currency").asText()).isEqualTo("INR");
        assertThat(payment.get("description").isNull()).as("null, but present").isTrue();
        assertThat(payment.get("amountMinor").asLong()).isEqualTo(4_381);
        assertThat(payment.get("paidBy").get("name").asText()).isEqualTo("Chen");
        assertThat(payment.get("paidBy").get("personId").asText()).isEqualTo(chen.toString());
        assertThat(payment.get("to").get("name").asText()).as("the owner's own record has the default label").isEqualTo("You");
        assertThat(payment.get("date").asText()).isEqualTo("2026-12-25");
        assertThat(payment.get("createdAt").asText()).matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d(\\.\\d{1,9})?Z");
        assertThat(payment.get("myPositionMinor").isNull()).isTrue();
        JsonNode lent = all.get(2);
        assertThat(lent.get("type").asText()).isEqualTo("EXPENSE");
        assertThat(lent.get("description").asText()).isEqualTo("Scooter");
        assertThat(lent.get("to").isNull()).as("null, but present").isTrue();
        assertThat(lent.get("groupId").asText()).isEqualTo(goa.toString());
        assertThat(all.get(3).get("currency").asText()).isEqualTo("USD");
        assertThat(positions(all)).as("the owner lent 10000 and keeps 1429; owes in the others, in the rent 1500")
                .containsExactly(null, null, 8_571L, -1_500L, -3_333L, -7_000L, 6_667L);
    }

    private static List<Long> positions(JsonNode all) {
        List<Long> positions = new ArrayList<>();
        all.forEach(item -> positions.add(item.get("myPositionMinor").isNull() ? null : item.get("myPositionMinor").asLong()));
        return positions;
    }

    @Test
    void anExpenseIsNullForTheOwnerWhoIsNotInvolvedAndPositiveForTheOwnerWhoPaidForOthersOnly() throws Exception {
        String between = id(addExpense(sub, goa, expense("Chai", 600, ben, "EQUAL", "2026-12-22", equally(ben, chen))));
        String forOthers = id(addExpense(sub, goa, expense("Gift", 4_000, asha, "EXACT", "2026-12-21",
                split(ben, 1_500L), split(chen, 2_500L))));
        String all = id(addExpense(sub, goa, expense("Solo", 900, asha, "EQUAL", "2026-12-20", equally(asha))));

        JsonNode feed = items(sub, "");

        assertThat(feed.get(0).get("id").asText()).isEqualTo(between);
        assertThat(feed.get(0).get("myPositionMinor").isNull()).as("not involved").isTrue();
        assertThat(feed.get(1).get("id").asText()).isEqualTo(forOthers);
        assertThat(feed.get(1).get("myPositionMinor").asLong()).as("paid, takes no part").isEqualTo(4_000);
        assertThat(feed.get(2).get("id").asText()).isEqualTo(all);
        assertThat(feed.get(2).get("myPositionMinor").asLong()).as("paid and shares all of it: lent nothing").isZero();
    }

    @Test
    void pagingFollowsTheCursorThroughEveryItemOnceInTheOrderOfTheFullList() throws Exception {
        UUID flat = createGroup(sub, "Flat", "INR", ben);
        for (int day = 10; day <= 17; day++) {
            addExpense(sub, goa, expense("Expense " + day, 100 + day, asha, "EQUAL", "2026-12-" + day, equally(asha, ben)));
            addSettlement(sub, flat, settlement(ben, asha, 10 + day, "2026-12-" + (day + 1)));
        }
        List<String> full = new ArrayList<>();
        items(sub, "?limit=200").forEach(item -> full.add(item.get("id").asText()));
        assertThat(full).hasSize(16).doesNotHaveDuplicates();

        for (int pageSize : new int[] {1, 3, 5, 15, 16, 17}) {
            assertThat(walk(sub, pageSize)).as("pages of " + pageSize).isEqualTo(full);
        }
        JsonNode lastPage = json(feed(sub, "?limit=16").andExpect(status().isOk()));
        assertThat(lastPage.get("nextBefore").isNull()).as("a full page that is also the last").isTrue();
    }

    @Test
    void itemsOfTheSameDateAndMomentAreOrderedPaymentsFirstThenByIdAndPagingNeverSkipsOrRepeatsOne() throws Exception {
        long group = fx.internalId("expense_group", goa);
        long self = fx.selfOf(sub);
        long friend = fx.internalId("person", ben);
        OffsetDateTime moment = OffsetDateTime.parse("2026-12-25T10:00:00Z");
        long older = insertExpense(sub, group, self, "2026-12-25", moment.minusSeconds(1));
        long firstExpense = insertExpense(sub, group, self, "2026-12-25", moment);
        long secondExpense = insertExpense(sub, group, friend, "2026-12-25", moment);
        long payment = insertPayment(sub, group, friend, self, "2026-12-25", moment);
        long newer = insertExpense(sub, group, self, "2026-12-25", moment.plusSeconds(1));
        long earlierDay = insertPayment(sub, group, self, friend, "2026-12-24", moment.plusSeconds(60));
        List<String> expected = Stream.of(
                        fx.publicId("expense", newer), fx.publicId("settlement", payment), fx.publicId("expense", secondExpense),
                        fx.publicId("expense", firstExpense), fx.publicId("expense", older), fx.publicId("settlement", earlierDay))
                .map(UUID::toString).toList();

        for (int pageSize : new int[] {1, 2, 3, 6}) {
            assertThat(walk(sub, pageSize)).as("pages of " + pageSize).isEqualTo(expected);
        }
    }

    private long insertExpense(UUID account, long group, long paidBy, String date, OffsetDateTime created) {
        return jdbc.sql("""
                INSERT INTO expenses.expense (owner_sub, group_id, description, amount_minor, paid_by, split_type, expense_date, created_at)
                VALUES (:sub, :group, 'Tied', 100, :paidBy, 'EQUAL', :date, :created) RETURNING id""")
                .param("sub", account).param("group", group).param("paidBy", paidBy)
                .param("date", LocalDate.parse(date)).param("created", created).query(Long.class).single();
    }

    private long insertPayment(UUID account, long group, long from, long to, String date, OffsetDateTime created) {
        return jdbc.sql("""
                INSERT INTO expenses.settlement (owner_sub, group_id, from_person, to_person, amount_minor, settled_on, created_at)
                VALUES (:sub, :group, :from, :to, 100, :date, :created) RETURNING id""")
                .param("sub", account).param("group", group).param("from", from).param("to", to)
                .param("date", LocalDate.parse(date)).param("created", created).query(Long.class).single();
    }

    @Test
    void anAccountSeesOnlyItsOwnItemsAndAnotherAccountsCursorReachesNothingOfTheFirst() throws Exception {
        UUID other = UUID.randomUUID();
        UUID otherSelf = selfPerson(other);
        UUID otherFriend = createPerson(other, "Eve");
        UUID otherGroup = createGroup(other, "Secret", "INR", otherFriend);
        addExpense(other, otherGroup, expense("Secret dinner", 5_000, otherSelf, "EQUAL", "2026-12-26", equally(otherSelf, otherFriend)));
        addSettlement(other, otherGroup, settlement(otherFriend, otherSelf, 1_000, "2026-12-26"));
        List<String> mine = new ArrayList<>();
        mine.add(id(addExpense(sub, goa, expense("Dinner", 10_001, asha, "EQUAL", "2026-12-22", equally(asha, ben, chen)))));
        mine.add(id(addSettlement(sub, goa, settlement(chen, asha, 100, "2026-12-23"))));

        List<String> others = new ArrayList<>();
        items(other, "").forEach(item -> others.add(item.get("id").asText()));
        String othersCursor = json(feed(other, "?limit=1").andExpect(status().isOk())).get("nextBefore").asText();

        assertThat(others).hasSize(2).doesNotContainAnyElementsOf(mine);
        assertThat(walk(sub, 50)).containsExactlyInAnyOrderElementsOf(mine);
        List<String> throughTheOthersCursor = new ArrayList<>();
        items(sub, "?before=" + othersCursor).forEach(item -> throughTheOthersCursor.add(item.get("id").asText()));
        assertThat(throughTheOthersCursor).isSubsetOf(mine);
        assertThat(feed(sub, "").andReturn().getResponse().getContentAsString())
                .doesNotContain("Secret").doesNotContain(otherSelf.toString());
    }

    @Test
    void anAccountThatHasNeverCalledHasAnEmptyFeedAndNothingIsCreatedForIt() throws Exception {
        UUID newcomer = UUID.randomUUID();

        feed(newcomer, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.nextBefore").value((Object) null));

        assertThat(jdbc.sql("SELECT count(*) FROM expenses.ledger_owner WHERE owner_sub = :sub").param("sub", newcomer)
                .query(Long.class).single()).isZero();
    }

    @Test
    void aDeletedExpenseAndADeletedGroupLeaveTheFeed() throws Exception {
        UUID flat = createGroup(sub, "Flat", "INR", ben);
        String dinner = id(addExpense(sub, goa, expense("Dinner", 10_001, asha, "EQUAL", "2026-12-22", equally(asha, ben))));
        addSettlement(sub, flat, settlement(ben, asha, 100, "2026-12-23"));
        assertThat(items(sub, "")).hasSize(2);

        mvc.perform(delete(API + "/groups/" + goa + "/expenses/" + dinner).with(as(sub))).andExpect(status().isNoContent());
        assertThat(items(sub, "")).hasSize(1);
        mvc.perform(delete(API + "/groups/" + flat + "?force=true").with(as(sub))).andExpect(status().isNoContent());

        assertThat(items(sub, "")).isEmpty();
    }

    @Test
    void theLimitIsCappedNotRejectedAndACursorThatIsNotOursIs400() throws Exception {
        addExpense(sub, goa, expense("Dinner", 10_001, asha, "EQUAL", "2026-12-22", equally(asha, ben)));
        addExpense(sub, goa, expense("Lunch", 500, asha, "EQUAL", "2026-12-23", equally(asha, ben)));

        assertThat(items(sub, "?limit=0")).as("capped up to one").hasSize(1);
        assertThat(items(sub, "?limit=-4")).hasSize(1);
        assertThat(items(sub, "?limit=100000")).hasSize(2);
        for (String cursor : List.of("garbage", encoded("v1:5"), encoded("v2:20000:1:10"), encoded("v3:20000:1:2:10"),
                encoded("v3:20000:1:0"), "")) {
            feed(sub, "?before=" + cursor).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("That page cursor isn't valid."));
        }
        feed(sub, "?limit=many").andExpect(status().isBadRequest());
    }

    private static String encoded(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
