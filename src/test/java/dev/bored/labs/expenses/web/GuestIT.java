package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** The two anonymous calculators over HTTP: who may call them, the shape of the bodies, strict numbers, and silence. */
@ExtendWith(OutputCaptureExtension.class)
class GuestIT extends AbstractIntegrationTest {

    private static final String UNREADABLE = "The request couldn't be read. Check the values and try again.";
    private static final String SPLIT = "/guest/split";
    private static final String COMPUTE = "/guest/compute";
    private static final String EQUAL_SPLIT = "{\"currency\":\"INR\",\"amountMinor\":10001,\"splitType\":\"EQUAL\","
            + "\"splits\":[{\"ref\":\"asha\"},{\"ref\":\"ben\",\"value\":null},{\"ref\":\"chen\"}]}";

    private ResultActions anonymous(String path, String body) throws Exception {
        return mvc.perform(post(API + path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void noSessionIsNeededAndTheAnswerIsTheOwedAmountOfEveryoneInTheOrderSent() throws Exception {
        anonymous(SPLIT, EQUAL_SPLIT)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owed[0].ref").value("asha"))
                .andExpect(jsonPath("$.owed[0].owedMinor").value(3334))
                .andExpect(jsonPath("$.owed[1].owedMinor").value(3334))
                .andExpect(jsonPath("$.owed[2].ref").value("chen"))
                .andExpect(jsonPath("$.owed[2].owedMinor").value(3333));
    }

    @Test
    void anEmptyLedgerWarmsTheServiceAndAnswersWithNothing() throws Exception {
        JsonNode answer = json(anonymous(COMPUTE, "{\"selfRef\":\"me\",\"people\":[],\"groups\":[]}").andExpect(status().isOk()));

        assertThat(answer.fieldNames()).toIterable().containsExactly("groups", "people", "totals");
        assertThat(answer.get("groups")).isEmpty();
        assertThat(answer.get("people")).isEmpty();
        assertThat(answer.get("totals")).isEmpty();
    }

    @Test
    void aLedgerIsComputedWithTheShapeOfTheContract() throws Exception {
        String body = "{\"selfRef\":\"asha\",\"people\":[{\"ref\":\"asha\"},{\"ref\":\"ben\"}],\"groups\":[{\"ref\":\"flat\","
                + "\"currency\":\"INR\",\"memberRefs\":[\"asha\",\"ben\"],\"expenses\":[{\"paidByRef\":\"asha\","
                + "\"amountMinor\":1000,\"splits\":[{\"ref\":\"asha\",\"owedMinor\":400},{\"ref\":\"ben\",\"owedMinor\":600}]}],"
                + "\"settlements\":[{\"fromRef\":\"ben\",\"toRef\":\"asha\",\"amountMinor\":100}]}]}";

        JsonNode answer = json(anonymous(COMPUTE, body).andExpect(status().isOk()));

        JsonNode flat = answer.get("groups").get(0);
        assertThat(flat.fieldNames()).toIterable().containsExactly("ref", "balances", "simplified", "original");
        assertThat(flat.get("balances").get(0).fieldNames()).toIterable().containsExactly("ref", "netMinor");
        assertThat(flat.get("balances").get(0).get("netMinor").asLong()).isEqualTo(500);
        assertThat(flat.get("simplified").get(0).fieldNames()).toIterable()
                .containsExactly("fromRef", "toRef", "amountMinor");
        assertThat(flat.get("simplified").get(0).get("fromRef").asText()).isEqualTo("ben");
        assertThat(flat.get("simplified").get(0).get("amountMinor").asLong()).isEqualTo(500);
        assertThat(answer.get("people").get(1).get("byCurrency").get(0).get("netMinor").asLong()).isEqualTo(-500);
        assertThat(answer.get("totals").get(0).get("owedToMeMinor").asLong()).isEqualTo(500);
    }

    @Test
    void aSignedInCallerMayUseThemToo() throws Exception {
        mvc.perform(post(API + SPLIT).with(as(UUID.randomUUID())).contentType(MediaType.APPLICATION_JSON).content(EQUAL_SPLIT))
                .andExpect(status().isOk());
    }

    @Test
    void everythingElseStillNeedsASession() throws Exception {
        mvc.perform(get(API + SPLIT)).andExpect(status().isUnauthorized());
        mvc.perform(post(API + "/guests").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(API + "/people").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ben\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(API + "/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void theCalculatorsAreOnlyForPost() throws Exception {
        mvc.perform(get(API + SPLIT).with(as(UUID.randomUUID()))).andExpect(status().isMethodNotAllowed());
        mvc.perform(get(API + COMPUTE).with(as(UUID.randomUUID()))).andExpect(status().isMethodNotAllowed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"\"", "\"has space\"", "\"dot.dot\"", "\"\\u00fcn\\u00ef\"", "\"x234567890x234567890x234567890x2345678901\"", "null"})
    void aRefThatBreaksTheShapeIsRefusedWithoutSayingWhat(String ref) throws Exception {
        String body = "{\"currency\":\"INR\",\"amountMinor\":100,\"splitType\":\"EQUAL\",\"splits\":[{\"ref\":" + ref + "}]}";

        ResultActions refused = anonymous(SPLIT, body).andExpect(status().isBadRequest());

        assertThat(json(refused).get("message").asText()).startsWith("Check the details you entered:")
                .doesNotContain("has space").doesNotContain("dot.dot");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"currency\":\"INR\"}", "{\"currency\":\"inr\",\"amountMinor\":100,\"splitType\":\"EQUAL\",\"splits\":[{\"ref\":\"a\"}]}",
            "{\"currency\":\"INR\",\"amountMinor\":0,\"splitType\":\"EQUAL\",\"splits\":[{\"ref\":\"a\"}]}",
            "{\"currency\":\"INR\",\"amountMinor\":100000000001,\"splitType\":\"EQUAL\",\"splits\":[{\"ref\":\"a\"}]}",
            "{\"currency\":\"INR\",\"amountMinor\":100,\"splitType\":\"EQUAL\",\"splits\":[]}",
            "{\"currency\":\"INR\",\"amountMinor\":100,\"splitType\":\"EQUAL\",\"splits\":null}",
            "{\"currency\":\"INR\",\"amountMinor\":100,\"splitType\":\"EQUAL\",\"splits\":[null]}",
            "{\"currency\":\"INR\",\"amountMinor\":100,\"splitType\":\"EXACT\",\"splits\":[{\"ref\":\"a\",\"value\":-1}]}"})
    void aSplitThatBreaksTheShapeIs400(String body) throws Exception {
        ResultActions refused = anonymous(SPLIT, body).andExpect(status().isBadRequest());

        assertThat(json(refused).get("message").asText()).startsWith("Check the details you entered:");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"selfRef\":\"a\"}", "{\"selfRef\":\"a\",\"people\":null,\"groups\":[]}",
            "{\"selfRef\":\"a\",\"people\":[null],\"groups\":[]}",
            "{\"selfRef\":\"a\",\"people\":[],\"groups\":[{\"ref\":\"g\",\"currency\":\"INR\",\"memberRefs\":[],\"expenses\":[]}]}",
            "{\"selfRef\":\"a\",\"people\":[],\"groups\":[{\"ref\":\"g\",\"currency\":\"INR\",\"memberRefs\":[],\"expenses\":[{\"paidByRef\":\"a\",\"amountMinor\":5,\"splits\":[]}],\"settlements\":[]}]}",
            "{\"selfRef\":\"a\",\"people\":[],\"groups\":[{\"ref\":\"g\",\"currency\":\"INR\",\"memberRefs\":[],\"expenses\":[],\"settlements\":[{\"fromRef\":\"a\",\"toRef\":\"b\",\"amountMinor\":0}]}]}",
            "{\"selfRef\":\"a b\",\"people\":[],\"groups\":[]}"})
    void aLedgerThatBreaksTheShapeIs400(String body) throws Exception {
        ResultActions refused = anonymous(COMPUTE, body).andExpect(status().isBadRequest());

        assertThat(json(refused).get("message").asText()).startsWith("Check the details you entered:");
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.5", "100.0", "1e2", "\"100\"", "true", "[100]", "1000000000000000000000"})
    void aNumberThatIsNotAnIntegerIsRefusedEverywhereANumberIsExpected(String number) throws Exception {
        String amount = "{\"currency\":\"INR\",\"amountMinor\":" + number + ",\"splitType\":\"EQUAL\",\"splits\":[{\"ref\":\"a\"}]}";
        String value = "{\"currency\":\"INR\",\"amountMinor\":100,\"splitType\":\"EXACT\",\"splits\":[{\"ref\":\"a\",\"value\":" + number + "}]}";
        String owed = "{\"selfRef\":\"a\",\"people\":[{\"ref\":\"a\"}],\"groups\":[{\"ref\":\"g\",\"currency\":\"INR\",\"memberRefs\":[\"a\"],"
                + "\"expenses\":[{\"paidByRef\":\"a\",\"amountMinor\":100,\"splits\":[{\"ref\":\"a\",\"owedMinor\":" + number + "}]}],\"settlements\":[]}]}";

        anonymous(SPLIT, amount).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(UNREADABLE));
        anonymous(SPLIT, value).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(UNREADABLE));
        anonymous(COMPUTE, owed).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(UNREADABLE));
    }

    @Test
    void theRulesBetweenThePartsAnswerAFixedSentenceThroughTheErrorEnvelope() throws Exception {
        String twice = "{\"currency\":\"INR\",\"amountMinor\":100,\"splitType\":\"EQUAL\",\"splits\":[{\"ref\":\"a\"},{\"ref\":\"a\"}]}";

        ResultActions refused = anonymous(SPLIT, twice).andExpect(status().isBadRequest());

        JsonNode body = json(refused);
        assertThat(body.fieldNames()).toIterable().containsExactlyInAnyOrder("status", "error", "message", "timestamp", "path");
        assertThat(body.get("message").asText()).isEqualTo("Each person can appear only once in the split.");
        assertThat(body.get("path").isTextual()).isTrue();
    }

    @Test
    void nothingThatWasSentIsLoggedNeitherForAnAnswerNorForARefusal(CapturedOutput output) throws Exception {
        String ledger = "{\"selfRef\":\"secret-marker-self\",\"people\":[{\"ref\":\"secret-marker-self\"},{\"ref\":\"secret-marker-friend\"}],"
                + "\"groups\":[{\"ref\":\"secret-marker-group\",\"currency\":\"INR\",\"memberRefs\":[\"secret-marker-self\","
                + "\"secret-marker-friend\"],\"expenses\":[{\"paidByRef\":\"secret-marker-self\",\"amountMinor\":987654321,"
                + "\"splits\":[{\"ref\":\"secret-marker-self\",\"owedMinor\":987654321}]}],\"settlements\":[]}]}";
        String ghost = ledger.replace("\"memberRefs\":[\"secret-marker-self\",\"secret-marker-friend\"]", "\"memberRefs\":[\"secret-marker-ghost\"]");
        String badShape = ledger.replace("secret-marker-group", "secret marker group");
        String unreadable = ledger.replace("987654321,\"splits\"", "\"secret-marker-text\",\"splits\"");

        anonymous(COMPUTE, ledger).andExpect(status().isOk());
        anonymous(COMPUTE, ghost).andExpect(status().isBadRequest());
        anonymous(COMPUTE, badShape).andExpect(status().isBadRequest());
        anonymous(COMPUTE, unreadable).andExpect(status().isBadRequest());

        assertThat(output.getAll()).doesNotContain("secret-marker").doesNotContain("secret marker").doesNotContain("987654321");
    }
}
