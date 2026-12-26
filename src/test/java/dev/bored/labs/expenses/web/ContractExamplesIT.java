package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.yaml.snakeyaml.Yaml;

/**
 * The worked examples of the contract, read from the contract itself and replayed against the API: the four ways to
 * split an expense, the balances of the Goa trip, and the two guest calculators. What the contract promises is what the
 * service answers. The ids of the examples stand for the people of the test.
 */
class ContractExamplesIT extends AbstractIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String ASHA = "7c9e2d41-3b58-4f6a-a1d0-5e8b94c2f307";
    private static final String BEN = "b2f4a8d6-19c3-4e75-8a02-d6c1e97f3b54";
    private static final String CHEN = "e5a1c7f9-62d4-4b38-9f10-0a3d8c5b6e72";
    private static final String SETTLEMENTS = "/paths/~1groups~1{groupId}~1settlements/post/";
    private static final String BALANCES = "/paths/~1groups~1{groupId}~1balances/get/responses/200/content/application~1json/example";

    private static JsonNode contract;

    private UUID sub;
    private UUID asha;
    private UUID ben;
    private UUID chen;
    private UUID goa;

    @BeforeAll
    static void readTheContract() throws IOException {
        try (Reader reader = Files.newBufferedReader(Path.of("docs", "api", "hisab-barabar-v1.openapi.yaml"))) {
            contract = MAPPER.readTree(MAPPER.writeValueAsString(new Yaml().load(reader)));
        }
    }

    @BeforeEach
    void theGoaGroup() throws Exception {
        sub = UUID.randomUUID();
        asha = selfPerson(sub);
        ben = createPerson(sub, "Ben");
        chen = createPerson(sub, "Chen");
        goa = createGroup(sub, "Goa trip", "INR", ben, chen);
    }

    private static JsonNode at(String pointer) {
        JsonNode found = contract.at(pointer);
        assertThat(found.isMissingNode()).as(pointer).isFalse();
        return found;
    }

    private static JsonNode example(String name) {
        return at("/components/examples/" + name + "/value");
    }

    /** The example as a request body, with the people of the example replaced by the people of this test. */
    private String real(JsonNode example) {
        return example.toString().replace(ASHA, asha.toString()).replace(BEN, ben.toString()).replace(CHEN, chen.toString());
    }

    /** An answer with the people of this test replaced by the people of the examples, and without the generated id. */
    private JsonNode inTheContract(JsonNode answer) throws IOException {
        ObjectNode shown = (ObjectNode) MAPPER.readTree(answer.toString()
                .replace(asha.toString(), ASHA).replace(ben.toString(), BEN).replace(chen.toString(), CHEN));
        shown.remove("id");
        return shown;
    }

    private static JsonNode withoutId(JsonNode example) {
        ObjectNode shown = example.deepCopy();
        shown.remove("id");
        return shown;
    }

    private ResultActions anonymous(String path, JsonNode body) throws Exception {
        return mvc.perform(post(API + path).contentType(MediaType.APPLICATION_JSON).content(body.toString()));
    }

    private JsonNode addedByExample(String type) throws Exception {
        return json(mvc.perform(post(API + "/groups/" + goa + "/expenses").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                .content(real(example("Expense" + type + "Request")))).andExpect(status().isCreated()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Equal", "Exact", "Percent", "Shares"})
    void theExpenseExamplesAreAnsweredWithTheOwedAmountsOfTheContract(String type) throws Exception {
        JsonNode created = addedByExample(type);

        assertThat(inTheContract(created)).isEqualTo(withoutId(example("Expense" + type + "Response")));
    }

    @Test
    void theGoaTripHasTheBalancesOfTheContract() throws Exception {
        for (String type : new String[] {"Equal", "Exact", "Percent", "Shares"}) {
            addedByExample(type);
        }
        JsonNode payment = json(mvc.perform(post(API + "/groups/" + goa + "/settlements").with(as(sub))
                .contentType(MediaType.APPLICATION_JSON)
                .content(real(at(SETTLEMENTS + "requestBody/content/application~1json/example"))))
                .andExpect(status().isCreated()));

        JsonNode balances = json(mvc.perform(get(API + "/groups/" + goa + "/balances").with(as(sub))).andExpect(status().isOk()));

        assertThat(inTheContract(payment))
                .isEqualTo(withoutId(at(SETTLEMENTS + "responses/201/content/application~1json/example")));
        assertThat(inTheContract(balances)).isEqualTo(at(BALANCES));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Equal", "Exact", "Percent", "Shares"})
    void theGuestSplitExamplesAreAnsweredWithTheirResponses(String type) throws Exception {
        JsonNode answer = json(anonymous("/guest/split", example("GuestSplit" + type + "Request")).andExpect(status().isOk()));

        assertThat(answer).isEqualTo(example("GuestSplit" + type + "Response"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Goa", "Empty"})
    void theGuestComputeExamplesAreAnsweredWithTheirResponses(String ledger) throws Exception {
        JsonNode answer = json(anonymous("/guest/compute", example("GuestCompute" + ledger + "Request")).andExpect(status().isOk()));

        assertThat(answer).isEqualTo(example("GuestCompute" + ledger + "Response"));
    }
}
