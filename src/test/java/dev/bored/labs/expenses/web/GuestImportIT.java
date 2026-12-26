package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * "Keep my guest data": a guest's ledger imported after signing in gives the numbers the guest calculator gave, down to
 * the way equally good ways to settle up are told apart, and a ledger of every guest limit goes through the import.
 * People are told apart by name, which is also their ref.
 */
class GuestImportIT extends AbstractIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String DAY = "2026-12-22";

    /** The people of an expense share it equally, in the order listed: the first ones get the extra units. */
    private record Expense(String payer, long amount, List<String> sharing) {

        long owed(int position) {
            return amount / sharing.size() + (position < amount % sharing.size() ? 1 : 0);
        }
    }

    private record Payment(String from, String to, long amount) {
    }

    private record Group(String name, List<String> members, List<Expense> expenses, List<Payment> payments) {
    }

    private record Ledger(String self, List<String> people, List<Group> groups) {
    }

    private final Map<String, UUID> ids = new HashMap<>();

    /** What the browser sends to the calculator. */
    private static ObjectNode guestOf(Ledger ledger) {
        ObjectNode guest = MAPPER.createObjectNode().put("selfRef", ledger.self());
        ArrayNode people = guest.putArray("people");
        ledger.people().forEach(name -> people.addObject().put("ref", name));
        ArrayNode groups = guest.putArray("groups");
        for (Group group : ledger.groups()) {
            ObjectNode node = groups.addObject().put("ref", group.name()).put("currency", "INR");
            ArrayNode members = node.putArray("memberRefs");
            group.members().forEach(members::add);
            ArrayNode expenses = node.putArray("expenses");
            for (Expense expense : group.expenses()) {
                ArrayNode splits = expenses.addObject().put("paidByRef", expense.payer()).put("amountMinor", expense.amount())
                        .putArray("splits");
                for (int i = 0; i < expense.sharing().size(); i++) {
                    splits.addObject().put("ref", expense.sharing().get(i)).put("owedMinor", expense.owed(i));
                }
            }
            ArrayNode payments = node.putArray("settlements");
            group.payments().forEach(payment -> payments.addObject().put("fromRef", payment.from()).put("toRef", payment.to())
                    .put("amountMinor", payment.amount()));
        }
        return guest;
    }

    /** What the signed-in guest sends to the import: the same ledger, with the amounts owed as exact amounts. */
    private ObjectNode documentOf(Ledger ledger) {
        ObjectNode document = MAPPER.createObjectNode().put("format", "LedgerExport").put("formatVersion", 1);
        ArrayNode people = document.putArray("people");
        for (String name : ledger.people()) {
            ids.put(name, UUID.randomUUID());
            people.addObject().put("id", ids.get(name).toString()).put("name", name).put("isSelf", name.equals(ledger.self()));
        }
        ArrayNode groups = document.putArray("groups");
        for (Group group : ledger.groups()) {
            ObjectNode node = groups.addObject().put("name", group.name()).put("currency", "INR");
            ArrayNode members = node.putArray("memberIds");
            group.members().forEach(name -> members.add(ids.get(name).toString()));
            ArrayNode expenses = node.putArray("expenses");
            for (Expense expense : group.expenses()) {
                ObjectNode created = expenses.addObject().put("description", "Expense").put("amountMinor", expense.amount())
                        .put("paidByPersonId", ids.get(expense.payer()).toString()).put("splitType", "EXACT").put("date", DAY);
                ArrayNode splits = created.putArray("splits");
                for (int i = 0; i < expense.sharing().size(); i++) {
                    splits.addObject().put("personId", ids.get(expense.sharing().get(i)).toString()).put("value", expense.owed(i));
                }
            }
            ArrayNode payments = node.putArray("settlements");
            group.payments().forEach(payment -> payments.addObject().put("fromPersonId", ids.get(payment.from()).toString())
                    .put("toPersonId", ids.get(payment.to()).toString()).put("amountMinor", payment.amount()).put("date", DAY));
        }
        return document;
    }

    private static List<String> strings(JsonNode array, Function<JsonNode, String> describe) {
        return StreamSupport.stream(array.spliterator(), false).map(describe).toList();
    }

    /** Imports the ledger into a new account and requires, group by group, what the guest calculator said. */
    private UUID importAndCompare(Ledger ledger) throws Exception {
        String document = MAPPER.writeValueAsString(documentOf(ledger));
        UUID account = UUID.randomUUID();
        selfPerson(account);
        mvc.perform(post(API + "/import").with(as(account)).contentType(MediaType.APPLICATION_JSON).content(document))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.peopleCreated").value(ledger.people().size() - 1))
                .andExpect(jsonPath("$.groupsCreated").value(ledger.groups().size()))
                .andExpect(jsonPath("$.expensesCreated").value(ledger.groups().stream().mapToInt(g -> g.expenses().size()).sum()))
                .andExpect(jsonPath("$.settlementsCreated").value(ledger.groups().stream().mapToInt(g -> g.payments().size()).sum()));
        assertThat(document.getBytes(StandardCharsets.UTF_8).length).as("bytes of the import").isLessThan(131_072);

        JsonNode viaGuest = json(mvc.perform(post(API + "/guest/compute").contentType(MediaType.APPLICATION_JSON)
                .content(MAPPER.writeValueAsString(guestOf(ledger)))).andExpect(status().isOk()));
        Map<String, String> names = new HashMap<>();
        json(mvc.perform(get(API + "/people?limit=200").with(as(account))).andExpect(status().isOk())).get("items")
                .forEach(person -> names.put(person.get("id").asText(),
                        person.get("isSelf").asBoolean() ? ledger.self() : person.get("name").asText()));
        Map<String, String> groupIds = new HashMap<>();
        json(mvc.perform(get(API + "/groups?limit=200").with(as(account))).andExpect(status().isOk())).get("items")
                .forEach(group -> groupIds.put(group.get("name").asText(), group.get("id").asText()));

        Function<JsonNode, String> transfer = t -> names.get(t.get("fromPersonId").asText()) + ">"
                + names.get(t.get("toPersonId").asText()) + ":" + t.get("amountMinor").asLong();
        Function<JsonNode, String> guestTransfer = t -> t.get("fromRef").asText() + ">" + t.get("toRef").asText() + ":"
                + t.get("amountMinor").asLong();
        for (int i = 0; i < ledger.groups().size(); i++) {
            Group group = ledger.groups().get(i);
            JsonNode guest = viaGuest.get("groups").get(i);
            JsonNode imported = json(mvc.perform(get(API + "/groups/" + groupIds.get(group.name()) + "/balances").with(as(account)))
                    .andExpect(status().isOk()));
            assertThat(strings(imported.get("balances"), b -> names.get(b.get("personId").asText()) + ":" + b.get("netMinor").asLong()))
                    .as(group.name() + ": balances")
                    .isEqualTo(strings(guest.get("balances"), b -> b.get("ref").asText() + ":" + b.get("netMinor").asLong()));
            assertThat(strings(imported.get("simplified"), transfer)).as(group.name() + ": simplified")
                    .isEqualTo(strings(guest.get("simplified"), guestTransfer));
            assertThat(strings(imported.get("original"), transfer)).as(group.name() + ": original")
                    .isEqualTo(strings(guest.get("original"), guestTransfer));
        }
        return account;
    }

    @Test
    void equallyGoodWaysToSettleUpAreToldApartTheSameWayBeforeAndAfterTheImport() throws Exception {
        // asha and ben are each owed 200, chen and dan each owe 200: who pays whom is a tie that only the order of the
        // people breaks, and asha is the third person the guest sent but the first one the account lists
        Ledger ledger = new Ledger("asha", List.of("ben", "chen", "asha", "dan"), List.of(new Group("trip",
                List.of("asha", "ben", "chen", "dan"),
                List.of(new Expense("asha", 200, List.of("chen", "dan")), new Expense("ben", 200, List.of("chen", "dan"))),
                List.of())));

        importAndCompare(ledger);

        JsonNode viaGuest = json(mvc.perform(post(API + "/guest/compute").contentType(MediaType.APPLICATION_JSON)
                .content(MAPPER.writeValueAsString(guestOf(ledger)))).andExpect(status().isOk())).get("groups").get(0);
        assertThat(strings(viaGuest.get("simplified"), t -> t.get("fromRef").asText() + ">" + t.get("toRef").asText()))
                .as("with the people in the order they were sent it would be dan>asha and chen>ben")
                .containsExactly("dan>ben", "chen>asha");
    }

    @Test
    void aLedgerOfEveryGuestLimitIsImportedWithTheNumbersTheGuestSaw() throws Exception {
        List<String> everyone = IntStream.range(0, 15).mapToObj(i -> "p" + i).toList();
        List<Group> groups = new ArrayList<>();
        for (int g = 0; g < 5; g++) {
            List<String> members = new ArrayList<>();
            for (int k = 0; k < 10; k++) {
                members.add(everyone.get((g * 3 + k) % 15));
            }
            List<Expense> expenses = new ArrayList<>();
            for (int i = 0; i < 30; i++) {
                expenses.add(new Expense(members.get(i % 10), 1_000 + 37L * i,
                        List.of(members.get(i % 10), members.get((i + 1) % 10), members.get((i + 2) % 10), members.get((i + 3) % 10))));
            }
            List<Payment> payments = new ArrayList<>();
            for (int i = 0; i < 15; i++) {
                payments.add(new Payment(members.get((i + 1) % 10), members.get(i % 10), 100L + i));
            }
            groups.add(new Group("g" + g, members, expenses, payments));
        }

        UUID account = importAndCompare(new Ledger("p0", everyone, groups));

        assertThat(jdbc.sql("SELECT count(*) FROM expenses.expense_split WHERE owner_sub = :sub").param("sub", account)
                .query(Long.class).single()).isEqualTo(600);
    }
}
