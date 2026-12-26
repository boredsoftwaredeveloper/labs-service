package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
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
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** The size of a body is limited per route: a whole guest ledger is allowed more than any other request. */
class BodyLimitsIT extends AbstractIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int GUEST_LIMIT = 131_072;
    private static final int IMPORT_LIMIT = 131_072;
    private static final String TOO_LARGE = "The request is too large.";

    /** A valid guest split padded with an unknown property to exactly this many bytes. */
    private static String guestSplitOf(int bytes) {
        String head = "{\"currency\":\"INR\",\"amountMinor\":100,\"splitType\":\"EQUAL\",\"splits\":[{\"ref\":\"a\"}],\"padding\":\"";
        String tail = "\"}";
        String body = head + "x".repeat(bytes - head.length() - tail.length()) + tail;
        assertThat(body.getBytes(StandardCharsets.UTF_8)).hasSize(bytes);
        return body;
    }

    private ResultActions guest(String body) throws Exception {
        return mvc.perform(post(API + "/guest/split").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void aGuestBodyOfExactlyTheLimitIsAcceptedAndOneByteMoreIsRefused() throws Exception {
        guest(guestSplitOf(GUEST_LIMIT)).andExpect(status().isOk());
        guest(guestSplitOf(GUEST_LIMIT) + " ").andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message").value(TOO_LARGE));
    }

    @Test
    void aGuestLedgerThatBreaksTheOldSmallerLimitIsAcceptedToo() throws Exception {
        String padding = "x".repeat(40_000);
        String ledger = "{\"selfRef\":\"a\",\"people\":[],\"groups\":[],\"padding\":\"" + padding + "\"}";

        mvc.perform(post(API + "/guest/compute").contentType(MediaType.APPLICATION_JSON).content(ledger))
                .andExpect(status().isOk());
    }

    @Test
    void theLargerLimitBelongsToTheGuestCalculatorsAlone() throws Exception {
        UUID sub = UUID.randomUUID();
        String padding = "x".repeat(20_000);

        mvc.perform(post(API + "/people").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ben\",\"padding\":\"" + padding + "\"}"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message").value(TOO_LARGE));
    }

    @Test
    void anImportBodyOfExactlyTheImportLimitIsAcceptedAndOneByteMoreIsRefused() throws Exception {
        UUID sub = UUID.randomUUID();
        String head = "{\"format\":\"LedgerExport\",\"formatVersion\":1,\"people\":[],\"groups\":[],\"padding\":\"";
        String tail = "\"}";
        String atTheLimit = head + "x".repeat(IMPORT_LIMIT - head.length() - tail.length()) + tail;
        assertThat(atTheLimit.getBytes(StandardCharsets.UTF_8)).hasSize(IMPORT_LIMIT);

        mvc.perform(post(API + "/import").with(as(sub)).contentType(MediaType.APPLICATION_JSON).content(atTheLimit))
                .andExpect(status().isCreated());
        mvc.perform(post(API + "/import").with(as(sub)).contentType(MediaType.APPLICATION_JSON).content(atTheLimit + " "))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message").value(TOO_LARGE));
    }

    @Test
    void theImportLimitBelongsToTheImportRouteAlone() throws Exception {
        UUID sub = UUID.randomUUID();
        String padding = "x".repeat(20_000);

        mvc.perform(post(API + "/groups").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Goa\",\"currency\":\"INR\",\"padding\":\"" + padding + "\"}"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message").value(TOO_LARGE));
    }

    @Test
    void aCallerWithoutASessionIsRefusedBeforeAnyBodyIsRead() throws Exception {
        String huge = "{\"name\":\"" + "x".repeat(1_000_000) + "\"}";

        mvc.perform(post(API + "/people").contentType(MediaType.APPLICATION_JSON).content(huge))
                .andExpect(status().isUnauthorized());
    }

    /**
     * 15 people with UUID refs, 5 groups of 10 members, 150 expenses of 4 participants and 75 payments: a full ledger
     * of the guest limits, with refs as long as the client's own ids usually are.
     */
    @Test
    void aFullTypicalGuestLedgerIsAcceptedWithRoomToSpare() throws Exception {
        ObjectNode ledger = MAPPER.createObjectNode();
        List<String> everyone = IntStream.range(0, 15).mapToObj(i -> UUID.randomUUID().toString()).toList();
        ledger.put("selfRef", everyone.get(0));
        ArrayNode people = ledger.putArray("people");
        everyone.forEach(ref -> people.addObject().put("ref", ref));
        ArrayNode groups = ledger.putArray("groups");
        for (int g = 0; g < 5; g++) {
            List<String> members = new ArrayList<>();
            for (int k = 0; k < 10; k++) {
                members.add(everyone.get((g * 3 + k) % 15));
            }
            ObjectNode group = groups.addObject().put("ref", UUID.randomUUID().toString()).put("currency", "INR");
            ArrayNode memberRefs = group.putArray("memberRefs");
            members.forEach(memberRefs::add);
            ArrayNode expenses = group.putArray("expenses");
            for (int i = 0; i < 30; i++) {
                long amount = 1_000 + 37L * i;
                ObjectNode expense = expenses.addObject().put("paidByRef", members.get(i % 10)).put("amountMinor", amount);
                ArrayNode splits = expense.putArray("splits");
                for (int j = 0; j < 4; j++) {
                    splits.addObject().put("ref", members.get((i + j) % 10)).put("owedMinor", amount / 4 + (j < amount % 4 ? 1 : 0));
                }
            }
            ArrayNode settlements = group.putArray("settlements");
            for (int i = 0; i < 15; i++) {
                settlements.addObject().put("fromRef", members.get(i % 10)).put("toRef", members.get((i + 1) % 10))
                        .put("amountMinor", 100L + i);
            }
        }
        String body = MAPPER.writeValueAsString(ledger);

        assertThat(body.getBytes(StandardCharsets.UTF_8).length).as("bytes of a full typical guest ledger")
                .isBetween(50_000, GUEST_LIMIT - 1);
        JsonNode answer = json(mvc.perform(post(API + "/guest/compute").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()));
        assertThat(answer.get("groups")).hasSize(5);
        assertThat(answer.get("people")).hasSize(15);
    }
}
