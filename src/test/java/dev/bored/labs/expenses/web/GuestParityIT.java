package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import dev.bored.labs.support.Bodies;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.StreamSupport;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

/**
 * The same random ledger through the signed-in API, where the numbers come from the database, and through
 * {@code /guest/compute}, where they come from Java: balances, both lists of transfers, what each person is owed per
 * currency and the totals must be equal. The two cannot drift apart without this failing.
 */
class GuestParityIT extends AbstractIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String[] CURRENCIES = {"INR", "USD", "EUR"};
    private static final String[] TYPES = {"EQUAL", "EXACT", "PERCENT", "SHARES"};

    private UUID sub;
    private final List<UUID> people = new ArrayList<>();
    private final Map<String, String> refs = new HashMap<>();

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12})
    void theSignedInLedgerAndTheGuestCalculatorGiveTheSameNumbers(long seed) throws Exception {
        Random random = new Random(seed);
        sub = UUID.randomUUID();
        people.add(selfPerson(sub));
        for (int i = 1, count = 2 + random.nextInt(7); i < count; i++) {
            people.add(createPerson(sub, "Person " + i));
        }
        ObjectNode ledger = MAPPER.createObjectNode().put("selfRef", "p0");
        ArrayNode guestPeople = ledger.putArray("people");
        for (int i = 0; i < people.size(); i++) {
            refs.put(people.get(i).toString(), "p" + i);
            guestPeople.addObject().put("ref", "p" + i);
        }
        ArrayNode guestGroups = ledger.putArray("groups");
        List<UUID> groups = new ArrayList<>();
        for (int i = 0, count = 1 + random.nextInt(3); i < count; i++) {
            groups.add(group(random, i, guestGroups));
        }

        JsonNode guest = json(mvc.perform(post(API + "/guest/compute").contentType(MediaType.APPLICATION_JSON)
                .content(MAPPER.writeValueAsString(ledger))).andExpect(status().isOk()));

        for (int i = 0; i < groups.size(); i++) {
            JsonNode signedIn = json(mvc.perform(get(API + "/groups/" + groups.get(i) + "/balances").with(as(sub)))
                    .andExpect(status().isOk()));
            JsonNode viaGuest = guest.get("groups").get(i);
            String group = "seed " + seed + ", group " + i + ": ";
            assertThat(strings(viaGuest.get("balances"), n -> n.get("ref").asText() + ":" + n.get("netMinor").asLong()))
                    .as(group + "balances").isEqualTo(strings(signedIn.get("balances"),
                            n -> refs.get(n.get("personId").asText()) + ":" + n.get("netMinor").asLong()));
            assertThat(strings(viaGuest.get("simplified"), n -> guestTransfer(n))).as(group + "simplified")
                    .isEqualTo(strings(signedIn.get("simplified"), this::signedInTransfer));
            assertThat(strings(viaGuest.get("original"), n -> guestTransfer(n))).as(group + "original")
                    .isEqualTo(strings(signedIn.get("original"), this::signedInTransfer));
        }
        JsonNode signedInPeople = json(mvc.perform(get(API + "/people/balances").with(as(sub))).andExpect(status().isOk()));
        assertThat(strings(guest.get("people"), n -> n.get("ref").asText() + "=" + strings(n.get("byCurrency"), this::net)))
                .as("what each person is owed per currency")
                .isEqualTo(strings(signedInPeople.get("people"),
                        n -> refs.get(n.get("personId").asText()) + "=" + strings(n.get("byCurrency"), this::net)));
        JsonNode overview = json(mvc.perform(get(API + "/overview").with(as(sub))).andExpect(status().isOk()));
        assertThat(guest.get("totals")).as("totals").isEqualTo(overview.get("totals"));
    }

    /** One group of a random size with random expenses and payments, made through the API and written for the guest. */
    private UUID group(Random random, int index, ArrayNode guestGroups) throws Exception {
        String currency = CURRENCIES[random.nextInt(CURRENCIES.length)];
        List<UUID> others = new ArrayList<>(people.subList(1, people.size()));
        Collections.shuffle(others, random);
        List<UUID> members = new ArrayList<>(List.of(people.get(0)));
        members.addAll(others.subList(0, 1 + random.nextInt(others.size())));
        UUID group = createGroup(sub, "Group " + index, currency, members.subList(1, members.size()).toArray(UUID[]::new));

        ObjectNode guest = guestGroups.addObject().put("ref", "g" + index).put("currency", currency);
        ArrayNode memberRefs = guest.putArray("memberRefs");
        members.forEach(member -> memberRefs.add(refs.get(member.toString())));
        ArrayNode expenses = guest.putArray("expenses");
        for (int i = 1 + random.nextInt(6); i > 0; i--) {
            expenses.add(expense(random, group, currency, members));
        }
        ArrayNode settlements = guest.putArray("settlements");
        for (int i = random.nextInt(4); i > 0; i--) {
            UUID from = members.get(random.nextInt(members.size()));
            UUID to = members.get((members.indexOf(from) + 1 + random.nextInt(members.size() - 1)) % members.size());
            long amount = 1 + random.nextLong(5_000);
            addSettlement(sub, group, Bodies.settlement(from, to, amount, "2026-12-25"));
            settlements.addObject().put("fromRef", refs.get(from.toString())).put("toRef", refs.get(to.toString()))
                    .put("amountMinor", amount);
        }
        return group;
    }

    /**
     * One expense of a random type, made through the API; what the guest sends is the owed amounts the API worked out,
     * and the guest's own split of the same expense must have worked out the same ones.
     */
    private ObjectNode expense(Random random, UUID group, String currency, List<UUID> members) throws Exception {
        UUID payer = members.get(random.nextInt(members.size()));
        List<UUID> sharing = new ArrayList<>(members);
        Collections.shuffle(sharing, random);
        sharing = sharing.subList(0, 1 + random.nextInt(sharing.size()));
        long amount = 1 + random.nextLong(random.nextBoolean() ? 30 : 2_000_000);
        String type = TYPES[random.nextInt(TYPES.length)];
        Long[] values = values(random, type, amount, sharing.size());

        String[] splits = new String[values.length];
        ObjectNode guestSplit = MAPPER.createObjectNode().put("currency", currency).put("amountMinor", amount)
                .put("splitType", type);
        ArrayNode guestSplits = guestSplit.putArray("splits");
        for (int i = 0; i < values.length; i++) {
            splits[i] = Bodies.split(sharing.get(i), values[i]);
            guestSplits.addObject().put("ref", refs.get(sharing.get(i).toString())).put("value", values[i]);
        }
        JsonNode created = addExpense(sub, group, Bodies.expense("Expense", amount, payer, type, "2026-12-22", splits));
        JsonNode owed = json(mvc.perform(post(API + "/guest/split").contentType(MediaType.APPLICATION_JSON)
                .content(MAPPER.writeValueAsString(guestSplit))).andExpect(status().isOk())).get("owed");

        ObjectNode guestExpense = MAPPER.createObjectNode().put("paidByRef", refs.get(payer.toString()))
                .put("amountMinor", amount);
        ArrayNode guestOwed = guestExpense.putArray("splits");
        for (int i = 0; i < values.length; i++) {
            long fromTheApi = created.get("splits").get(i).get("owedMinor").asLong();
            assertThat(owed.get(i).get("owedMinor").asLong()).as(type + " of " + amount + ", person " + i).isEqualTo(fromTheApi);
            guestOwed.addObject().put("ref", owed.get(i).get("ref").asText()).put("owedMinor", fromTheApi);
        }
        return guestExpense;
    }

    /** The values of a split that follow its rules: none for EQUAL, and for the others as many as there are people. */
    private static Long[] values(Random random, String type, long amount, int count) {
        Long[] values = new Long[count];
        if ("EXACT".equals(type) || "PERCENT".equals(type)) {
            long total = "EXACT".equals(type) ? amount : 10_000;
            long[] cuts = new long[count + 1];
            for (int i = 1; i < count; i++) {
                cuts[i] = random.nextLong(total + 1);
            }
            cuts[count] = total;
            Arrays.sort(cuts);
            for (int i = 0; i < count; i++) {
                values[i] = cuts[i + 1] - cuts[i];
            }
        } else if ("SHARES".equals(type)) {
            for (int i = 0; i < count; i++) {
                values[i] = (long) random.nextInt(10);
            }
            values[random.nextInt(count)] += 1;
        }
        return values;
    }

    private static List<String> strings(JsonNode array, Function<JsonNode, String> describe) {
        return StreamSupport.stream(array.spliterator(), false).map(describe).toList();
    }

    private String net(JsonNode currencyNet) {
        return currencyNet.get("currency").asText() + ":" + currencyNet.get("netMinor").asLong();
    }

    private static String guestTransfer(JsonNode transfer) {
        return transfer.get("fromRef").asText() + ">" + transfer.get("toRef").asText() + ":" + transfer.get("amountMinor").asLong();
    }

    private String signedInTransfer(JsonNode transfer) {
        return refs.get(transfer.get("fromPersonId").asText()) + ">" + refs.get(transfer.get("toPersonId").asText()) + ":"
                + transfer.get("amountMinor").asLong();
    }
}
