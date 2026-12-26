package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Bodies.equally;
import static dev.bored.labs.support.Bodies.expense;
import static dev.bored.labs.support.Bodies.settlement;
import static dev.bored.labs.support.Bodies.split;
import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** The export of everything an account owns and the import of such a document, with the Goa trip of the contract. */
class ExportImportIT extends AbstractIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String NOT_A_LEDGER = "This is not a LedgerExport document of version 1.";
    private static final String NOT_MEMBER = "Everyone named must be a member of the group.";
    private static final String DATE = "The date must be a real calendar date written YYYY-MM-DD, from 2000-01-01 to 2100-12-31.";
    private static final String CHECK_THE_DETAILS = "Check the details you entered:";
    private static final String UNREADABLE = "The request couldn't be read. Check the values and try again.";

    /** A change that makes a document break a rule, and the sentence the refusal must be. */
    private record Break(Consumer<ObjectNode> change, String message) {
    }

    private UUID sub;
    private UUID asha;
    private UUID ben;
    private UUID chen;
    private UUID goa;

    @BeforeEach
    void theGoaTrip() throws Exception {
        sub = UUID.randomUUID();
        asha = selfPerson(sub);
        JsonNode friend = json(mvc.perform(post(API + "/people").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Ben\",\"email\":\"Ben@Example.com\"}")).andExpect(status().isCreated()));
        ben = UUID.fromString(friend.get("id").asText());
        chen = createPerson(sub, "Chen");
        goa = createGroup(sub, "Goa trip", "INR", ben, chen);
        addExpense(sub, goa, expense("Dinner", 10_001, asha, "EQUAL", "2026-12-22", equally(asha, ben, chen)));
        addExpense(sub, goa, expense("Cottage", 12_000, ben, "EXACT", "2026-12-23",
                split(asha, 7_000L), split(ben, 3_000L), split(chen, 2_000L)));
        addExpense(sub, goa, expense("Fuel", 9_999, chen, "PERCENT", "2026-12-23",
                split(asha, 3_334L), split(ben, 3_333L), split(chen, 3_333L)));
        addExpense(sub, goa, expense("Scooter", 10_000, asha, "SHARES", "2026-12-24",
                split(asha, 1L), split(ben, 2L), split(chen, 4L)));
        addSettlement(sub, goa, settlement(chen, asha, 4_381, "2026-12-25"));
    }

    private JsonNode export(UUID account) throws Exception {
        return json(mvc.perform(get(API + "/export").with(as(account))).andExpect(status().isOk()));
    }

    private ResultActions importing(UUID account, JsonNode document) throws Exception {
        return mvc.perform(post(API + "/import").with(as(account)).contentType(MediaType.APPLICATION_JSON)
                .content(MAPPER.writeValueAsString(document)));
    }

    /** The document with every id replaced by its place in the list of people, and without the time of the export. */
    private static String normalised(JsonNode document) throws Exception {
        ObjectNode copy = document.deepCopy();
        copy.remove("exportedAt");
        String text = MAPPER.writeValueAsString(copy);
        JsonNode people = document.get("people");
        for (int i = 0; i < people.size(); i++) {
            text = text.replace(people.get(i).get("id").asText(), "person-" + i);
        }
        return text;
    }

    private long count(String table, UUID account) {
        return jdbc.sql("SELECT count(*) FROM expenses." + table + " WHERE owner_sub = :sub").param("sub", account)
                .query(Long.class).single();
    }

    /** People, groups, expenses and payments the account holds. */
    private List<Long> counts(UUID account) {
        return List.of(count("person", account), count("expense_group", account), count("expense", account),
                count("settlement", account));
    }

    @Test
    void anExportHasTheShapeOfTheContractAndNeverTheFullEmail() throws Exception {
        JsonNode document = export(sub);

        assertThat(document.fieldNames()).toIterable()
                .containsExactly("format", "formatVersion", "exportedAt", "people", "groups");
        assertThat(document.get("format").asText()).isEqualTo("LedgerExport");
        assertThat(document.get("formatVersion").asInt()).isEqualTo(1);
        assertThat(document.get("exportedAt").asText()).matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\dZ");
        JsonNode people = document.get("people");
        assertThat(people).hasSize(3);
        assertThat(people.get(0).fieldNames()).toIterable().containsExactly("id", "name", "isSelf");
        assertThat(people.get(0).get("id").asText()).isEqualTo(asha.toString());
        assertThat(people.get(0).get("name").asText()).isEqualTo("You");
        assertThat(people.get(0).get("isSelf").asBoolean()).isTrue();
        assertThat(people.get(1).fieldNames()).toIterable().containsExactly("id", "name", "isSelf", "emailMasked");
        assertThat(people.get(1).get("emailMasked").asText()).isEqualTo("b***@example.com");
        assertThat(people.get(2).fieldNames()).toIterable().containsExactly("id", "name", "isSelf");
        assertThat(document.toString()).doesNotContain("ben@example.com").doesNotContain("\"email\"");
    }

    @Test
    void aGroupIsExportedWithItsMembersItsExpensesOldestFirstAndTheValuesThatWereSent() throws Exception {
        JsonNode group = export(sub).get("groups").get(0);

        assertThat(group.fieldNames()).toIterable().containsExactly("name", "currency", "memberIds", "expenses", "settlements");
        assertThat(group.get("name").asText()).isEqualTo("Goa trip");
        assertThat(group.get("currency").asText()).isEqualTo("INR");
        List<String> members = new ArrayList<>();
        group.get("memberIds").forEach(member -> members.add(member.asText()));
        assertThat(members).containsExactly(asha.toString(), ben.toString(), chen.toString());
        List<String> descriptions = new ArrayList<>();
        group.get("expenses").forEach(expense -> descriptions.add(expense.get("description").asText()));
        assertThat(descriptions).as("by date, and by creation within a date")
                .containsExactly("Dinner", "Cottage", "Fuel", "Scooter");
        JsonNode dinner = group.get("expenses").get(0);
        assertThat(dinner.fieldNames()).toIterable()
                .containsExactly("description", "amountMinor", "paidByPersonId", "splitType", "date", "splits");
        assertThat(dinner.get("amountMinor").asLong()).isEqualTo(10_001);
        assertThat(dinner.get("paidByPersonId").asText()).isEqualTo(asha.toString());
        assertThat(dinner.get("date").asText()).isEqualTo("2026-12-22");
        assertThat(dinner.get("splits").get(0).fieldNames()).toIterable().containsExactly("personId", "value");
        assertThat(dinner.get("splits").get(1).get("value").isNull()).as("an equal split has no values: null").isTrue();
        JsonNode scooter = group.get("expenses").get(3);
        assertThat(scooter.get("splitType").asText()).isEqualTo("SHARES");
        assertThat(scooter.get("splits").get(2).get("personId").asText()).isEqualTo(chen.toString());
        assertThat(scooter.get("splits").get(2).get("value").asLong()).isEqualTo(4);
        JsonNode payment = group.get("settlements").get(0);
        assertThat(payment.fieldNames()).toIterable().containsExactly("fromPersonId", "toPersonId", "amountMinor", "date");
        assertThat(payment.get("fromPersonId").asText()).isEqualTo(chen.toString());
        assertThat(payment.get("amountMinor").asLong()).isEqualTo(4_381);
    }

    @Test
    void anAccountThatHasNeverCalledExportsOnlyItsOwnRecordAndNothingOfAnotherAccountIsIncluded() throws Exception {
        JsonNode document = export(UUID.randomUUID());

        assertThat(document.get("people")).hasSize(1);
        assertThat(document.get("people").get(0).get("isSelf").asBoolean()).isTrue();
        assertThat(document.get("groups")).isEmpty();
        assertThat(document.toString()).doesNotContain("Goa trip").doesNotContain("Cottage").doesNotContain(ben.toString());
        assertThat(export(sub).toString()).doesNotContain(document.get("people").get(0).get("id").asText());
    }

    @Test
    void anExportImportedIntoANewAccountGivesTheSameLedgerWithTheSameBalances() throws Exception {
        JsonNode exported = export(sub);
        ObjectNode document = exported.deepCopy();
        ObjectNode bens = (ObjectNode) document.get("people").get(1);
        bens.remove("emailMasked");
        bens.put("email", "ben@example.com");
        UUID other = UUID.randomUUID();
        selfPerson(other);

        importing(other, document).andExpect(status().isCreated())
                .andExpect(jsonPath("$.peopleCreated").value(2))
                .andExpect(jsonPath("$.groupsCreated").value(1))
                .andExpect(jsonPath("$.expensesCreated").value(4))
                .andExpect(jsonPath("$.settlementsCreated").value(1));

        assertThat(normalised(export(other))).isEqualTo(normalised(exported));
        String imported = json(mvc.perform(get(API + "/groups").with(as(other))).andExpect(status().isOk()))
                .get("items").get(0).get("id").asText();
        JsonNode mine = json(mvc.perform(get(API + "/groups/" + goa + "/balances").with(as(sub))).andExpect(status().isOk()));
        JsonNode theirs = json(mvc.perform(get(API + "/groups/" + imported + "/balances").with(as(other)))
                .andExpect(status().isOk()));
        assertThat(theirs.get("balances")).isEqualTo(replaceIds(mine.get("balances"), exported, export(other)));
        assertThat(theirs.get("simplified")).hasSize(1);
        assertThat(theirs.get("original")).hasSize(3);
    }

    /** What the first account's answer would say with the people of the second account, matched by place in the list. */
    private static JsonNode replaceIds(JsonNode answer, JsonNode from, JsonNode to) throws Exception {
        String text = MAPPER.writeValueAsString(answer);
        for (int i = 0; i < from.get("people").size(); i++) {
            text = text.replace(from.get("people").get(i).get("id").asText(), to.get("people").get(i).get("id").asText());
        }
        return MAPPER.readTree(text);
    }

    @Test
    void anImportOnlyAddsAndThePersonMarkedAsTheOwnerIsTheOwnersOwnRecord() throws Exception {
        UUID other = UUID.randomUUID();
        UUID boss = selfPerson(other);
        mvc.perform(put(API + "/me").with(as(other)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"label\":\"Boss\",\"defaultCurrency\":\"INR\"}")).andExpect(status().isOk());
        UUID dan = createPerson(other, "Dan");
        UUID flat = createGroup(other, "Flat", "USD", dan);
        addExpense(other, flat, expense("Rent", 3_000, boss, "EQUAL", "2026-12-01", equally(boss, dan)));

        importing(other, export(sub)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.peopleCreated").value(2));

        assertThat(counts(other)).as("people, groups, expenses, payments").containsExactly(4L, 2L, 5L, 1L);
        mvc.perform(get(API + "/me").with(as(other)))
                .andExpect(jsonPath("$.label").value("Boss"))
                .andExpect(jsonPath("$.selfPersonId").value(boss.toString()));
        assertThat(json(mvc.perform(get(API + "/groups/" + flat + "/expenses").with(as(other))).andExpect(status().isOk()))
                .get("items")).hasSize(1);
        JsonNode groups = json(mvc.perform(get(API + "/groups").with(as(other))).andExpect(status().isOk())).get("items");
        assertThat(groups.get(0).get("name").asText()).isEqualTo("Goa trip");
        assertThat(groups.get(0).get("memberCount").asInt()).isEqualTo(3);
        assertThat(groups.get(0).get("myBalanceMinor").asLong()).as("the owner's own record is in the group").isEqualTo(524);
        assertThat(counts(sub)).as("nothing of the source account changed").containsExactly(3L, 1L, 4L, 1L);
    }

    @Test
    void aFirstCallOfAnAccountMayBeAnImport() throws Exception {
        UUID newcomer = UUID.randomUUID();

        importing(newcomer, export(sub)).andExpect(status().isCreated());

        assertThat(counts(newcomer)).containsExactly(3L, 1L, 4L, 1L);
    }

    @Test
    void anEmailIsStoredNormalisedAndTheMaskedOneInTheDocumentIsIgnored() throws Exception {
        UUID other = UUID.randomUUID();
        selfPerson(other);
        ObjectNode document = export(sub).deepCopy();
        ObjectNode bens = (ObjectNode) document.get("people").get(1);
        bens.remove("emailMasked");
        bens.put("email", "Ben@Example.COM");
        ((ObjectNode) document.get("people").get(2)).put("emailMasked", "c***@wrong.com");

        importing(other, document).andExpect(status().isCreated());

        Map<String, String> masked = new LinkedHashMap<>();
        json(mvc.perform(get(API + "/people").with(as(other))).andExpect(status().isOk())).get("items")
                .forEach(person -> masked.put(person.get("name").asText(),
                        person.has("emailMasked") ? person.get("emailMasked").asText() : null));
        assertThat(masked.get("Ben")).isEqualTo("b***@example.com");
        assertThat(masked.get("Chen")).isNull();
        assertThat(jdbc.sql("SELECT email FROM expenses.person WHERE owner_sub = :sub AND name = 'Ben'").param("sub", other)
                .query(String.class).single()).isEqualTo("ben@example.com");
    }

    /** A small valid document: the owner and Ben, one group with a dinner and a payment. */
    private static ObjectNode small() throws Exception {
        return (ObjectNode) MAPPER.readTree("""
                {"format":"LedgerExport","formatVersion":1,
                 "people":[{"id":"%1$s","name":"Asha","isSelf":true},{"id":"%2$s","name":"Ben","isSelf":false}],
                 "groups":[{"name":"Goa trip","currency":"INR","memberIds":["%1$s","%2$s"],
                   "expenses":[{"description":"Dinner","amountMinor":10001,"paidByPersonId":"%1$s","splitType":"EQUAL",
                     "date":"2026-12-22","splits":[{"personId":"%1$s","value":null},{"personId":"%2$s","value":null}]}],
                   "settlements":[{"fromPersonId":"%2$s","toPersonId":"%1$s","amountMinor":500,"date":"2026-12-25"}]}]}
                """.formatted(UUID.randomUUID(), UUID.randomUUID()));
    }

    private static ObjectNode group(ObjectNode document) {
        return (ObjectNode) document.get("groups").get(0);
    }

    private static ObjectNode expenseOf(ObjectNode document) {
        return (ObjectNode) group(document).get("expenses").get(0);
    }

    private static ObjectNode paymentOf(ObjectNode document) {
        return (ObjectNode) group(document).get("settlements").get(0);
    }

    private static ObjectNode person(ObjectNode document, int index) {
        return (ObjectNode) document.get("people").get(index);
    }

    /** A person of the document who is not in its group. */
    private static String outsider(ObjectNode document) {
        String id = UUID.randomUUID().toString();
        ((ArrayNode) document.get("people")).addObject().put("id", id).put("name", "Eve").put("isSelf", false);
        return id;
    }

    @Test
    void aDocumentThatBreaksARuleIsRefusedWithAFixedSentenceAndNothingIsStored() throws Exception {
        Map<String, Break> breaks = new LinkedHashMap<>();
        breaks.put("another format", new Break(doc -> doc.put("format", "Other"), NOT_A_LEDGER));
        breaks.put("another version", new Break(doc -> doc.put("formatVersion", 2), NOT_A_LEDGER));
        breaks.put("two people marked as the owner",
                new Break(doc -> person(doc, 1).put("isSelf", true), "Only one person can be marked as the owner."));
        breaks.put("a person id twice", new Break(doc -> person(doc, 1).put("id", person(doc, 0).get("id").asText()),
                "Each person of the document needs an id of their own."));
        breaks.put("a member who is not a person", new Break(
                doc -> ((ArrayNode) group(doc).get("memberIds")).add(UUID.randomUUID().toString()),
                "Every member of a group must be one of the people."));
        breaks.put("a payer outside the group",
                new Break(doc -> expenseOf(doc).put("paidByPersonId", outsider(doc)), NOT_MEMBER));
        breaks.put("a participant outside the group", new Break(
                doc -> ((ObjectNode) expenseOf(doc).get("splits").get(1)).put("personId", outsider(doc)), NOT_MEMBER));
        breaks.put("a person twice in a split", new Break(
                doc -> ((ObjectNode) expenseOf(doc).get("splits").get(1)).put("personId", person(doc, 0).get("id").asText()),
                "Each person can appear only once in the split."));
        breaks.put("a payment from outside the group",
                new Break(doc -> paymentOf(doc).put("fromPersonId", outsider(doc)), NOT_MEMBER));
        breaks.put("a payment to oneself",
                new Break(doc -> paymentOf(doc).put("toPersonId", person(doc, 1).get("id").asText()),
                        "A payment needs two different people."));
        breaks.put("a date that is not one", new Break(doc -> expenseOf(doc).put("date", "2026-02-30"), DATE));
        breaks.put("a payment dated outside the window", new Break(doc -> paymentOf(doc).put("date", "2101-01-01"), DATE));
        breaks.put("an equal split with a value", new Break(doc -> ((ObjectNode) expenseOf(doc).get("splits").get(0)).put("value", 5),
                "An equal split takes no values. Leave them out."));
        breaks.put("exact amounts that do not add up", new Break(doc -> {
            expenseOf(doc).put("splitType", "EXACT");
            ((ObjectNode) expenseOf(doc).get("splits").get(0)).put("value", 1);
            ((ObjectNode) expenseOf(doc).get("splits").get(1)).put("value", 1);
        }, "The amounts must add up to the amount of the expense."));
        breaks.put("a currency that does not exist", new Break(doc -> group(doc).put("currency", "XXZ"),
                "That currency isn't recognised."));
        UUID other = UUID.randomUUID();
        selfPerson(other);

        for (Map.Entry<String, Break> broken : breaks.entrySet()) {
            ObjectNode document = small();
            broken.getValue().change().accept(document);

            JsonNode answer = json(importing(other, document).andExpect(status().isBadRequest()));

            assertThat(answer.get("message").asText()).as(broken.getKey()).isEqualTo(broken.getValue().message());
        }
        assertThat(counts(other)).as("nothing was stored").containsExactly(1L, 0L, 0L, 0L);
    }

    @Test
    void aDocumentThatBreaksTheShapeIs400WithoutSayingWhat() throws Exception {
        Map<String, Consumer<ObjectNode>> breaks = new LinkedHashMap<>();
        breaks.put("no people", doc -> doc.remove("people"));
        breaks.put("no groups", doc -> doc.remove("groups"));
        breaks.put("no format", doc -> doc.remove("format"));
        breaks.put("no version", doc -> doc.remove("formatVersion"));
        breaks.put("a person without isSelf", doc -> person(doc, 0).remove("isSelf"));
        breaks.put("a person without an id", doc -> person(doc, 0).remove("id"));
        breaks.put("a blank name", doc -> person(doc, 1).put("name", "   "));
        breaks.put("a name of 61 characters", doc -> person(doc, 1).put("name", "n".repeat(61)));
        breaks.put("an email that is not one", doc -> person(doc, 1).put("email", "not-an-email"));
        breaks.put("a group without a name", doc -> group(doc).remove("name"));
        breaks.put("a member twice", doc -> ((ArrayNode) group(doc).get("memberIds")).add(person(doc, 0).get("id").asText()));
        breaks.put("a group without expenses", doc -> group(doc).remove("expenses"));
        breaks.put("an expense without splits", doc -> expenseOf(doc).putArray("splits"));
        breaks.put("an amount of zero", doc -> expenseOf(doc).put("amountMinor", 0));
        breaks.put("a payment without an amount", doc -> paymentOf(doc).remove("amountMinor"));
        UUID other = UUID.randomUUID();
        selfPerson(other);

        for (Map.Entry<String, Consumer<ObjectNode>> broken : breaks.entrySet()) {
            ObjectNode document = small();
            broken.getValue().accept(document);

            JsonNode answer = json(importing(other, document).andExpect(status().isBadRequest()));

            assertThat(answer.get("message").asText()).as(broken.getKey()).startsWith(CHECK_THE_DETAILS)
                    .doesNotContain("not-an-email").doesNotContain("nnnnnnnnnn");
        }
        assertThat(counts(other)).as("nothing was stored").containsExactly(1L, 0L, 0L, 0L);
    }

    @Test
    void numbersAreStrictInADocumentToo() throws Exception {
        UUID other = UUID.randomUUID();
        selfPerson(other);
        String document = MAPPER.writeValueAsString(small());
        List<String> bodies = new ArrayList<>();
        for (String number : List.of("10.5", "\"100\"", "1e2", "true")) {
            bodies.add(document.replace("\"amountMinor\":10001", "\"amountMinor\":" + number));
        }
        bodies.add(document.replace("\"formatVersion\":1", "\"formatVersion\":\"1\""));

        for (String body : bodies) {
            mvc.perform(post(API + "/import").with(as(other)).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(UNREADABLE));
        }
        assertThat(counts(other)).containsExactly(1L, 0L, 0L, 0L);
    }

    @Test
    void aDocumentThatBreaksALimitByItselfIs400AndStoresNothing() throws Exception {
        ObjectNode manyPeople = small();
        for (int i = 0; i < 199; i++) {
            ((ArrayNode) manyPeople.get("people")).addObject().put("id", UUID.randomUUID().toString())
                    .put("name", "Person " + i).put("isSelf", false);
        }
        ObjectNode manyGroups = small();
        for (int i = 0; i < 50; i++) {
            ((ArrayNode) manyGroups.get("groups")).add(group(small()).deepCopy().put("name", "Group " + i));
        }
        ObjectNode crowdedGroup = small();
        for (int i = 0; i < 29; i++) {
            String friend = UUID.randomUUID().toString();
            ((ArrayNode) crowdedGroup.get("people")).addObject().put("id", friend).put("name", "Friend " + i).put("isSelf", false);
            ((ArrayNode) group(crowdedGroup).get("memberIds")).add(friend);
        }
        assertThat(manyPeople.get("people")).hasSize(201);
        assertThat(manyGroups.get("groups")).hasSize(51);
        assertThat(group(crowdedGroup).get("memberIds")).hasSize(31);
        UUID other = UUID.randomUUID();
        selfPerson(other);

        for (ObjectNode document : List.of(manyPeople, manyGroups, crowdedGroup)) {
            importing(other, document).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("The document holds more than one account can hold."));
        }
        assertThat(counts(other)).containsExactly(1L, 0L, 0L, 0L);
    }

    /**
     * An account with this many people, groups, expenses and payments. The first of everything is made through the API,
     * the rest by SQL: the limits count rows, and an API call for each would take minutes.
     */
    private UUID accountHolding(int people, int groups, int expenses, int settlements) throws Exception {
        UUID account = UUID.randomUUID();
        UUID self = selfPerson(account);
        UUID friend = createPerson(account, "Friend");
        UUID base = createGroup(account, "Base", "INR", friend);
        long group = fx.internalId("expense_group", base);
        long selfId = fx.internalId("person", self);
        long friendId = fx.internalId("person", friend);
        jdbc.sql("INSERT INTO expenses.person (owner_sub, name) SELECT :sub, 'Person ' || n FROM generate_series(1, :count) n")
                .param("sub", account).param("count", people - 2).update();
        jdbc.sql("INSERT INTO expenses.expense_group (owner_sub, name, currency) SELECT :sub, 'Group ' || n, 'INR' FROM generate_series(1, :count) n")
                .param("sub", account).param("count", groups - 1).update();
        jdbc.sql("""
                INSERT INTO expenses.expense (owner_sub, group_id, description, amount_minor, paid_by, split_type, expense_date)
                SELECT :sub, :group, 'Expense ' || n, 100, :payer, 'EQUAL', CURRENT_DATE FROM generate_series(1, :count) n""")
                .param("sub", account).param("group", group).param("payer", selfId).param("count", expenses).update();
        jdbc.sql("""
                INSERT INTO expenses.settlement (owner_sub, group_id, from_person, to_person, amount_minor, settled_on)
                SELECT :sub, :group, :from, :to, 100, CURRENT_DATE FROM generate_series(1, :count)""")
                .param("sub", account).param("group", group).param("from", friendId).param("to", selfId)
                .param("count", settlements).update();
        assertThat(counts(account)).containsExactly((long) people, (long) groups, (long) expenses, (long) settlements);
        return account;
    }

    @ParameterizedTest
    @CsvSource({
            "200, 1, 0, 0, 200 people",
            "2, 50, 0, 0, 50 groups",
            "2, 1, 5000, 0, 5000 expenses",
            "2, 1, 0, 2000, 2000 settlements"})
    void anImportThatWouldTakeTheAccountPastALimitIs409AndStoresNothing(int people, int groups, int expenses,
                                                                       int settlements, String limit) throws Exception {
        UUID account = accountHolding(people, groups, expenses, settlements);

        importing(account, small()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The import would take the account past " + limit + "."));

        assertThat(counts(account)).containsExactly((long) people, (long) groups, (long) expenses, (long) settlements);
    }

    @ParameterizedTest
    @CsvSource({"199, 1, 0, 0", "2, 49, 0, 0", "2, 1, 4999, 0", "2, 1, 0, 1999"})
    void anImportThatTakesTheAccountExactlyToALimitIsAccepted(int people, int groups, int expenses, int settlements)
            throws Exception {
        UUID account = accountHolding(people, groups, expenses, settlements);

        importing(account, small()).andExpect(status().isCreated());

        assertThat(counts(account)).containsExactly(people + 1L, groups + 1L, expenses + 1L, settlements + 1L);
    }
}
