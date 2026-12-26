package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Bodies.equally;
import static dev.bored.labs.support.Bodies.expense;
import static dev.bored.labs.support.Bodies.expenseUpdate;
import static dev.bored.labs.support.Bodies.split;
import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** The expenses of a group: what is stored, what comes back, the rules, paging, edits and deletes. */
class ExpensesIT extends AbstractIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String CHECK_THE_DETAILS = "Check the details you entered:";
    private static final String STALE = "This was changed after you read it. Reload and try again.";

    private UUID sub;
    private UUID asha;
    private UUID ben;
    private UUID chen;
    private UUID dan;
    private UUID goa;

    @BeforeEach
    void aGroupOfFourPeople() throws Exception {
        sub = UUID.randomUUID();
        asha = selfPerson(sub);
        ben = createPerson(sub, "Ben");
        chen = createPerson(sub, "Chen");
        dan = createPerson(sub, "Dan");
        goa = createGroup(sub, "Goa trip", "INR", ben, chen, dan);
    }

    private ResultActions post(UUID group, String body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(API + "/groups/" + group + "/expenses").with(as(sub))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions post(String body) throws Exception {
        return post(goa, body);
    }

    private ResultActions put(UUID expense, String body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.put(API + "/groups/" + goa + "/expenses/" + expense).with(as(sub))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions list(String query) throws Exception {
        return mvc.perform(get(API + "/groups/" + goa + "/expenses" + query).with(as(sub)));
    }

    private JsonNode items(String query) throws Exception {
        return json(list(query).andExpect(status().isOk())).get("items");
    }

    private UUID id(JsonNode expense) {
        return UUID.fromString(expense.get("id").asText());
    }

    /** A valid expense: 10001 paid by Asha, shared equally by Asha, Ben and Chen. */
    private String dinner() {
        return expense("Dinner at the beach shack", 10_001, asha, "EQUAL", "2026-12-22", equally(asha, ben, chen));
    }

    private static String with(String body, String field, String rawJson) throws Exception {
        ObjectNode node = (ObjectNode) MAPPER.readTree(body);
        node.set(field, MAPPER.readTree(rawJson));
        return MAPPER.writeValueAsString(node);
    }

    private static String without(String body, String field) throws Exception {
        ObjectNode node = (ObjectNode) MAPPER.readTree(body);
        node.remove(field);
        return MAPPER.writeValueAsString(node);
    }

    private static List<Long> owed(JsonNode expense) {
        List<Long> owed = new ArrayList<>();
        expense.get("splits").forEach(split -> owed.add(split.get("owedMinor").asLong()));
        return owed;
    }

    private static List<String> people(JsonNode expense) {
        List<String> people = new ArrayList<>();
        expense.get("splits").forEach(split -> people.add(split.get("personId").asText()));
        return people;
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM expenses." + table + " WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single();
    }

    /** What each member of the group is owed (positive) or owes (negative), by the view every balance comes from. */
    private Map<UUID, Long> nets() {
        Map<UUID, Long> nets = new HashMap<>();
        jdbc.sql("""
                SELECT p.public_id, n.net_minor FROM expenses.member_net n
                JOIN expenses.person p ON p.owner_sub = n.owner_sub AND p.id = n.person_id
                WHERE n.owner_sub = :sub""").param("sub", sub)
                .query((rs, row) -> nets.put(rs.getObject("public_id", UUID.class), rs.getLong("net_minor"))).list();
        return nets;
    }

    /** The rows of an expense's splits, as person, owed, value and position, in position order. */
    private List<String> rows(UUID expense) {
        return jdbc.sql("""
                SELECT p.public_id, s.owed_minor, s.split_value, s.position FROM expenses.expense_split s
                JOIN expenses.person p ON p.owner_sub = s.owner_sub AND p.id = s.person_id
                JOIN expenses.expense e ON e.owner_sub = s.owner_sub AND e.id = s.expense_id
                WHERE e.public_id = :expense ORDER BY s.position""").param("expense", expense)
                .query((rs, row) -> rs.getObject("public_id", UUID.class) + ":" + rs.getLong("owed_minor") + ":"
                        + rs.getObject("split_value", Long.class) + ":" + rs.getInt("position")).list();
    }

    private void assertRefused(String name, ResultActions result, int status, String message) throws Exception {
        result.andExpect(status().is(status));
        JsonNode body = json(result);
        assertThat(body.get("message").asText()).as(name).isEqualTo(message);
        assertThat(body.get("status").asInt()).as(name).isEqualTo(status);
    }

    @Test
    void anEqualExpenseIsCreatedWithTheShapeOfTheContractAndTheOwedAmountsOfTheWorkedExample() throws Exception {
        JsonNode created = json(post(dinner()).andExpect(status().isCreated()));

        assertThat(created.fieldNames()).toIterable().containsExactlyInAnyOrder(
                "id", "version", "description", "amountMinor", "paidByPersonId", "splitType", "date", "splits");
        assertThat(UUID.fromString(created.get("id").asText())).isNotNull();
        assertThat(created.get("version").asLong()).isZero();
        assertThat(created.get("description").asText()).isEqualTo("Dinner at the beach shack");
        assertThat(created.get("amountMinor").asLong()).isEqualTo(10_001);
        assertThat(created.get("paidByPersonId").asText()).isEqualTo(asha.toString());
        assertThat(created.get("splitType").asText()).isEqualTo("EQUAL");
        assertThat(created.get("date").asText()).isEqualTo("2026-12-22");
        assertThat(people(created)).containsExactly(asha.toString(), ben.toString(), chen.toString());
        assertThat(owed(created)).containsExactly(3_334L, 3_334L, 3_333L);
        for (JsonNode split : created.get("splits")) {
            assertThat(split.fieldNames()).toIterable().containsExactlyInAnyOrder("personId", "value", "owedMinor");
            assertThat(split.has("value")).as("value is present, as an explicit null").isTrue();
            assertThat(split.get("value").isNull()).isTrue();
        }
        assertThat(count("expense")).isEqualTo(1);
        assertThat(count("expense_split")).isEqualTo(3);
        assertThat(nets()).containsOnly(Map.entry(asha, 6_667L), Map.entry(ben, -3_334L), Map.entry(chen, -3_333L));
    }

    @Test
    void exactPercentAndSharesExpensesKeepTheValueThatWasSentAndOweWhatTheEngineComputed() throws Exception {
        JsonNode exact = addExpense(sub, goa, expense("Taxi", 12_000, ben, "EXACT", "2026-12-23",
                split(asha, 7_000L), split(ben, 3_000L), split(chen, 2_000L)));
        JsonNode percent = addExpense(sub, goa, expense("Hotel", 9_999, chen, "PERCENT", "2026-12-23",
                split(asha, 3_334L), split(ben, 3_333L), split(chen, 3_333L)));
        JsonNode shares = addExpense(sub, goa, expense("Scooter", 10_000, asha, "SHARES", "2026-12-24",
                split(asha, 1L), split(ben, 2L), split(chen, 4L)));

        assertThat(owed(exact)).containsExactly(7_000L, 3_000L, 2_000L);
        assertThat(owed(percent)).containsExactly(3_333L, 3_333L, 3_333L);
        assertThat(owed(shares)).containsExactly(1_429L, 2_857L, 5_714L);
        assertThat(exact.get("splits").get(0).get("value").asLong()).isEqualTo(7_000);
        assertThat(percent.get("splits").get(0).get("value").asLong()).isEqualTo(3_334);
        assertThat(shares.get("splits").get(2).get("value").asLong()).isEqualTo(4);
        assertThat(rows(id(percent))).hasSize(3).first().asString().endsWith(":3333:3334:0");
    }

    @Test
    void theParticipantsKeepTheOrderTheyWereSentInAndItDecidesTheRoundingTies() throws Exception {
        JsonNode created = addExpense(sub, goa, expense("Snacks", 100, asha, "EQUAL", "2026-12-22", equally(chen, asha, ben)));

        assertThat(people(created)).containsExactly(chen.toString(), asha.toString(), ben.toString());
        assertThat(owed(created)).containsExactly(34L, 33L, 33L);
        assertThat(rows(id(created))).extracting(row -> row.substring(row.lastIndexOf(':') + 1)).containsExactly("0", "1", "2");
        assertThat(people(items("").get(0))).containsExactly(chen.toString(), asha.toString(), ben.toString());

        JsonNode tie = addExpense(sub, goa, expense("One unit", 1, asha, "SHARES", "2026-12-21",
                split(ben, 1L), split(asha, 1L)));
        assertThat(owed(tie)).containsExactly(1L, 0L);
    }

    @Test
    void aPayerWhoDoesNotShareTheExpenseIsAllowed() throws Exception {
        addExpense(sub, goa, expense("Gift", 3_000, asha, "EXACT", "2026-12-22", split(ben, 1_500L), split(chen, 1_500L)));

        assertThat(nets()).containsOnly(Map.entry(asha, 3_000L), Map.entry(ben, -1_500L), Map.entry(chen, -1_500L));
    }

    @Test
    void theDescriptionIsStrippedAndAnEveryDayAmountOfTheLargestSizeIsAccepted() throws Exception {
        JsonNode created = addExpense(sub, goa, expense("  Dinner  ", 100_000_000_000L, asha, "EQUAL", "2100-12-31",
                equally(asha)));

        assertThat(created.get("description").asText()).isEqualTo("Dinner");
        assertThat(created.get("amountMinor").asLong()).isEqualTo(100_000_000_000L);
        assertThat(created.get("date").asText()).isEqualTo("2100-12-31");
    }

    @Test
    void theRequestsThatBreakTheShapeOfTheContractAreRefusedAndStoreNothing() throws Exception {
        String valid = dinner();
        Map<String, String> bodies = new java.util.LinkedHashMap<>();
        bodies.put("no description", without(valid, "description"));
        bodies.put("empty description", with(valid, "description", "\"\""));
        bodies.put("blank description", with(valid, "description", "\"   \""));
        bodies.put("description with a control character", with(valid, "description", "\"Din\\u0007ner\""));
        bodies.put("description over 100 characters", with(valid, "description", "\"" + "x".repeat(101) + "\""));
        bodies.put("no amount", without(valid, "amountMinor"));
        bodies.put("null amount", with(valid, "amountMinor", "null"));
        bodies.put("amount zero", with(valid, "amountMinor", "0"));
        bodies.put("negative amount", with(valid, "amountMinor", "-5"));
        bodies.put("amount over the largest", with(valid, "amountMinor", "100000000001"));
        bodies.put("no payer", without(valid, "paidByPersonId"));
        bodies.put("no split type", without(valid, "splitType"));
        bodies.put("no date", without(valid, "date"));
        bodies.put("no splits", without(valid, "splits"));
        bodies.put("empty splits", with(valid, "splits", "[]"));
        bodies.put("a split without a person", with(valid, "splits", "[{\"value\":null}]"));
        bodies.put("a null split", with(valid, "splits", "[null]"));
        bodies.put("a negative value", with(valid, "splits", "[{\"personId\":\"" + asha + "\",\"value\":-1}]"));
        bodies.put("a value over the largest", with(valid, "splits",
                "[{\"personId\":\"" + asha + "\",\"value\":100000000001}]"));
        StringBuilder thirtyOne = new StringBuilder("[");
        for (int i = 0; i < 31; i++) {
            thirtyOne.append(i == 0 ? "" : ",").append(split(UUID.randomUUID(), null));
        }
        bodies.put("thirty-one splits", with(valid, "splits", thirtyOne + "]"));

        for (Map.Entry<String, String> body : bodies.entrySet()) {
            ResultActions result = post(body.getValue()).andExpect(status().isBadRequest());
            assertThat(json(result).get("message").asText()).as(body.getKey()).startsWith(CHECK_THE_DETAILS);
        }
        assertThat(count("expense")).isZero();
    }

    @Test
    void theRequestsThatBreakTheRulesOfTheExpenseAreRefusedWithAFixedSentenceAndStoreNothing() throws Exception {
        String date = "The date must be a real calendar date written YYYY-MM-DD, from 2000-01-01 to 2100-12-31.";
        String notMember = "Everyone named must be a member of the group.";
        UUID outsider = createPerson(sub, "Eve");
        String valid = dinner();

        assertRefused("date with a time", post(with(valid, "date", "\"2026-12-22T10:00:00Z\"")), 400, date);
        assertRefused("date as a number", post(with(valid, "date", "20261222")), 400, date);
        assertRefused("date as an array", post(with(valid, "date", "[2026,12,22]")), 400,
                "The request couldn't be read. Check the values and try again.");
        assertRefused("date not on the calendar", post(with(valid, "date", "\"2026-02-30\"")), 400, date);
        assertRefused("date written the other way round", post(with(valid, "date", "\"22-12-2026\"")), 400, date);
        assertRefused("date before the window", post(with(valid, "date", "\"1999-12-31\"")), 400, date);
        assertRefused("date after the window", post(with(valid, "date", "\"2101-01-01\"")), 400, date);
        assertRefused("a person twice", post(expense("Dinner", 100, asha, "EQUAL", "2026-12-22", equally(asha, ben, asha))), 400,
                "Each person can appear only once in the split.");
        assertRefused("a payer outside the group", post(expense("Dinner", 100, outsider, "EQUAL", "2026-12-22", equally(asha, ben))),
                400, notMember);
        assertRefused("a participant outside the group", post(expense("Dinner", 100, asha, "EQUAL", "2026-12-22", equally(asha, outsider))),
                400, notMember);
        assertRefused("an equal split with a value", post(expense("Dinner", 100, asha, "EQUAL", "2026-12-22",
                split(asha, 50L), split(ben, null))), 400, "An equal split takes no values. Leave them out.");
        assertRefused("exact amounts that do not add up", post(expense("Dinner", 100, asha, "EXACT", "2026-12-22",
                split(asha, 60L), split(ben, 30L))), 400, "The amounts must add up to the amount of the expense.");
        assertRefused("exact without a value", post(expense("Dinner", 100, asha, "EXACT", "2026-12-22",
                split(asha, 100L), split(ben, null))), 400, "Give every person a value for this kind of split.");
        assertRefused("percentages that do not add up", post(expense("Dinner", 100, asha, "PERCENT", "2026-12-22",
                split(asha, 5_000L), split(ben, 4_999L))), 400, "The percentages must add up to 10000 basis points (100%).");
        assertRefused("shares that are all zero", post(expense("Dinner", 100, asha, "SHARES", "2026-12-22",
                split(asha, 0L), split(ben, 0L))), 400, "At least one person needs a share above zero.");
        assertRefused("more shares than allowed", post(expense("Dinner", 100, asha, "SHARES", "2026-12-22",
                split(asha, 1_000_001L), split(ben, 1L))), 400, "Each number of shares must be a whole number from 0 to 1000000.");
        assertRefused("percentages above the total", post(expense("Dinner", 100, asha, "PERCENT", "2026-12-22",
                split(asha, 10_001L), split(ben, 0L))), 400, "Each percentage must be a whole number of basis points from 0 to 10000.");
        assertThat(count("expense")).isZero();
    }

    @Test
    void aPersonWhoIsUnknownOrBelongsToAnotherAccountIs404ExactlyLikeEachOther() throws Exception {
        UUID stranger = createPerson(UUID.randomUUID(), "Stranger");

        JsonNode foreign = json(post(expense("Dinner", 100, asha, "EQUAL", "2026-12-22", equally(asha, stranger)))
                .andExpect(status().isNotFound()));
        JsonNode unknown = json(post(expense("Dinner", 100, asha, "EQUAL", "2026-12-22", equally(asha, UUID.randomUUID())))
                .andExpect(status().isNotFound()));
        JsonNode foreignPayer = json(post(expense("Dinner", 100, stranger, "EQUAL", "2026-12-22", equally(asha)))
                .andExpect(status().isNotFound()));

        assertThat(foreign.get("message").asText()).isEqualTo("That person does not exist.")
                .isEqualTo(unknown.get("message").asText()).isEqualTo(foreignPayer.get("message").asText());
        assertThat(count("expense")).isZero();
    }

    @Test
    void anUnknownGroupIs404() throws Exception {
        assertRefused("create", post(UUID.randomUUID(), dinner()), 404, "That group does not exist.");
        assertRefused("list", mvc.perform(get(API + "/groups/" + UUID.randomUUID() + "/expenses").with(as(sub))), 404,
                "That group does not exist.");
    }

    @Test
    void theListIsNewestFirstByDateThenByCreationAndPagesWithACursor() throws Exception {
        UUID first = id(addExpense(sub, goa, expense("First", 100, asha, "EQUAL", "2026-12-20", equally(asha, ben))));
        UUID second = id(addExpense(sub, goa, expense("Second", 100, asha, "EQUAL", "2026-12-22", equally(asha, ben))));
        UUID third = id(addExpense(sub, goa, expense("Third", 100, asha, "EQUAL", "2026-12-22", equally(asha, ben))));
        UUID fourth = id(addExpense(sub, goa, expense("Fourth", 100, asha, "EQUAL", "2026-12-21", equally(asha, ben))));
        UUID fifth = id(addExpense(sub, goa, expense("Fifth", 100, asha, "EQUAL", "2026-12-25", equally(asha, ben))));

        List<UUID> seen = new ArrayList<>();
        String before = null;
        int pages = 0;
        do {
            JsonNode page = json(list("?limit=2" + (before == null ? "" : "&before=" + before)).andExpect(status().isOk()));
            assertThat(page.fieldNames()).toIterable().containsExactlyInAnyOrder("items", "nextBefore");
            page.get("items").forEach(item -> seen.add(id(item)));
            before = page.get("nextBefore").isNull() ? null : page.get("nextBefore").asText();
            pages++;
        } while (before != null);

        assertThat(seen).containsExactly(fifth, third, second, fourth, first);
        assertThat(pages).isEqualTo(3);
        assertThat(items("").size()).isEqualTo(5);
    }

    @Test
    void aGroupWithoutExpensesHasAnEmptyPageAndAnExplicitNullCursor() throws Exception {
        JsonNode page = json(list("").andExpect(status().isOk()));

        assertThat(page.get("items")).isEmpty();
        assertThat(page.has("nextBefore")).isTrue();
        assertThat(page.get("nextBefore").isNull()).isTrue();
    }

    @Test
    void theLimitIsCappedNotRejectedAndACursorThatIsNotOursIs400() throws Exception {
        addExpense(sub, goa, dinner());
        addExpense(sub, goa, dinner());

        assertThat(items("?limit=0")).hasSize(1);
        assertThat(items("?limit=-4")).hasSize(1);
        assertThat(items("?limit=100000")).hasSize(2);
        list("?limit=abc").andExpect(status().isBadRequest());
        for (String cursor : List.of("garbage", "!!!", "djE6NQ", "djI6NTo2", "djI6MTo1")) {
            list("?before=" + cursor).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("That page cursor isn't valid."));
        }
    }

    @Test
    void anEditReplacesTheExpenseRecomputesTheOwedAmountsAndCountsTheVersionUp() throws Exception {
        UUID expense = id(addExpense(sub, goa, dinner()));

        JsonNode edited = json(put(expense, expenseUpdate(0, "Dinner at the beach shack (tip included)", 10_001, asha,
                "EQUAL", "2026-12-22", equally(asha, ben, chen))).andExpect(status().isOk()));

        assertThat(edited.get("id").asText()).isEqualTo(expense.toString());
        assertThat(edited.get("version").asLong()).isEqualTo(1);
        assertThat(edited.get("description").asText()).isEqualTo("Dinner at the beach shack (tip included)");
        assertThat(owed(edited)).containsExactly(3_334L, 3_334L, 3_333L);

        JsonNode again = json(put(expense, expenseUpdate(1, "Dinner", 9_000, ben, "EXACT", "2026-12-23",
                split(asha, 4_000L), split(ben, 5_000L))).andExpect(status().isOk()));
        assertThat(again.get("version").asLong()).isEqualTo(2);
        assertThat(owed(again)).containsExactly(4_000L, 5_000L);
        JsonNode listed = items("").get(0);
        assertThat(listed.get("version").asLong()).isEqualTo(2);
        assertThat(listed.get("paidByPersonId").asText()).isEqualTo(ben.toString());
        assertThat(listed.get("date").asText()).isEqualTo("2026-12-23");
        assertThat(count("expense")).isEqualTo(1);
        assertThat(nets()).containsOnly(Map.entry(asha, -4_000L), Map.entry(ben, 4_000L));
    }

    @Test
    void anIdenticalEditStillCountsTheVersionUp() throws Exception {
        UUID expense = id(addExpense(sub, goa, dinner()));

        JsonNode edited = json(put(expense, with(dinner(), "version", "0")).andExpect(status().isOk()));

        assertThat(edited.get("version").asLong()).isEqualTo(1);
    }

    @Test
    void anEditCanAddRemoveAndReorderParticipantsAndKeepsTheValuesSent() throws Exception {
        UUID expense = id(addExpense(sub, goa, expense("Rent", 100, asha, "SHARES", "2026-12-22",
                split(asha, 1L), split(ben, 1L), split(chen, 2L))));

        JsonNode edited = json(put(expense, expenseUpdate(0, "Rent", 100, asha, "SHARES", "2026-12-22",
                split(dan, 3L), split(chen, 1L), split(ben, 1L))).andExpect(status().isOk()));

        assertThat(people(edited)).containsExactly(dan.toString(), chen.toString(), ben.toString());
        assertThat(owed(edited)).containsExactly(60L, 20L, 20L);
        assertThat(rows(expense)).containsExactly(dan + ":60:3:0", chen + ":20:1:1", ben + ":20:1:2");
        assertThat(people(items("").get(0))).containsExactly(dan.toString(), chen.toString(), ben.toString());
        assertThat(count("expense_split")).isEqualTo(3);
    }

    @Test
    void aStaleVersionIsAConflictAndChangesNothing() throws Exception {
        UUID expense = id(addExpense(sub, goa, dinner()));
        put(expense, with(dinner(), "version", "0")).andExpect(status().isOk());

        assertRefused("stale", put(expense, expenseUpdate(0, "Changed", 500, asha, "EQUAL", "2026-12-22", equally(asha))),
                409, STALE);
        assertRefused("from the future", put(expense, expenseUpdate(7, "Changed", 500, asha, "EQUAL", "2026-12-22", equally(asha))),
                409, STALE);

        JsonNode unchanged = items("").get(0);
        assertThat(unchanged.get("description").asText()).isEqualTo("Dinner at the beach shack");
        assertThat(unchanged.get("version").asLong()).isEqualTo(1);
        assertThat(count("expense_split")).isEqualTo(3);
    }

    @Test
    void anEditNeedsTheVersionAndAnUnknownOrAnotherGroupsExpenseIs404() throws Exception {
        UUID expense = id(addExpense(sub, goa, dinner()));
        UUID flat = createGroup(sub, "Flat", "INR");

        put(expense, dinner()).andExpect(status().isBadRequest());
        put(expense, with(dinner(), "version", "-1")).andExpect(status().isBadRequest());
        put(expense, with(dinner(), "version", "null")).andExpect(status().isBadRequest());
        assertRefused("unknown", put(UUID.randomUUID(), with(dinner(), "version", "0")), 404, "That expense does not exist.");
        assertRefused("of another group", mvc.perform(MockMvcRequestBuilders.put(API + "/groups/" + flat + "/expenses/" + expense).with(as(sub))
                .contentType(MediaType.APPLICATION_JSON)
                .content(with(expense("Dinner", 100, asha, "EQUAL", "2026-12-22", equally(asha)), "version", "0"))),
                404, "That expense does not exist.");
        assertThat(items("").get(0).get("version").asLong()).isZero();
    }

    @Test
    void anEditNamingAPersonWhoIsNotAMemberIs400AndChangesNothing() throws Exception {
        UUID expense = id(addExpense(sub, goa, dinner()));
        UUID outsider = createPerson(sub, "Eve");

        assertRefused("outsider", put(expense, expenseUpdate(0, "Dinner", 100, asha, "EQUAL", "2026-12-22",
                equally(asha, outsider))), 400, "Everyone named must be a member of the group.");

        assertThat(items("").get(0).get("version").asLong()).isZero();
        assertThat(count("expense_split")).isEqualTo(3);
    }

    @Test
    void aDeletedExpenseIsGoneWithItsSplitsAndTheBalancesFollow() throws Exception {
        UUID kept = id(addExpense(sub, goa, expense("Taxi", 12_000, ben, "EXACT", "2026-12-23",
                split(asha, 7_000L), split(ben, 3_000L), split(chen, 2_000L))));
        UUID deleted = id(addExpense(sub, goa, dinner()));
        assertThat(nets().get(asha)).isEqualTo(6_667 - 7_000);

        mvc.perform(delete(API + "/groups/" + goa + "/expenses/" + deleted).with(as(sub))).andExpect(status().isNoContent());

        assertThat(items("")).hasSize(1);
        assertThat(id(items("").get(0))).isEqualTo(kept);
        assertThat(count("expense")).isEqualTo(1);
        assertThat(count("expense_split")).isEqualTo(3);
        assertThat(nets()).containsOnly(Map.entry(asha, -7_000L), Map.entry(ben, 9_000L), Map.entry(chen, -2_000L));
        assertRefused("again", mvc.perform(delete(API + "/groups/" + goa + "/expenses/" + deleted).with(as(sub))), 404,
                "That expense does not exist.");
    }

    @Test
    void anExpenseOfAnotherGroupIsNotDeletedThroughThisOne() throws Exception {
        UUID expense = id(addExpense(sub, goa, dinner()));
        UUID flat = createGroup(sub, "Flat", "INR");

        assertRefused("of another group", mvc.perform(delete(API + "/groups/" + flat + "/expenses/" + expense).with(as(sub))),
                404, "That expense does not exist.");
        assertRefused("in an unknown group", mvc.perform(delete(API + "/groups/" + UUID.randomUUID() + "/expenses/" + expense)
                .with(as(sub))), 404, "That expense does not exist.");

        assertThat(count("expense")).isEqualTo(1);
    }

    @Test
    void theGroupShowsTheOwnersBalanceThatTheExpensesLeave() throws Exception {
        addExpense(sub, goa, dinner());

        mvc.perform(get(API + "/groups/" + goa).with(as(sub)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myBalanceMinor").value(6_667));
    }

    @Test
    void theGroupsCurrencyIsLockedOnceItHasAnExpense() throws Exception {
        addExpense(sub, goa, dinner());

        mvc.perform(MockMvcRequestBuilders.put(API + "/groups/" + goa).with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Goa trip\",\"currency\":\"USD\",\"version\":0}"))
                .andExpect(status().isConflict());
    }
}
