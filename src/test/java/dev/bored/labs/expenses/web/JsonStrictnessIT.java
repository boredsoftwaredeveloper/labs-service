package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The JSON of the whole API is strict about numbers: Spring's defaults would read {@code 10.5} as 10, {@code "100"} as
 * 100 and {@code 1e2} as 100, which is how money gets corrupted. The group's {@code version} and the money numbers of
 * the expense and payment requests are the integers this is checked on; the dates are checked with the expenses.
 */
class JsonStrictnessIT extends AbstractIntegrationTest {

    private static final String UNREADABLE = "The request couldn't be read. Check the values and try again.";

    private UUID sub;
    private UUID group;

    @BeforeEach
    void aGroupAtVersionZero() throws Exception {
        sub = UUID.randomUUID();
        group = createGroup(sub, "Goa trip", "INR");
    }

    private ResultActions rename(String versionJson) throws Exception {
        return mvc.perform(put(API + "/groups/" + group).with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Renamed\",\"currency\":\"INR\",\"version\":" + versionJson + "}"));
    }

    private JsonNode theGroup() throws Exception {
        return json(mvc.perform(get(API + "/groups/" + group).with(as(sub))).andExpect(status().isOk()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.0", "10.5", "1e0", "1E2", "0e0", "\"0\"", "\" 0\"", "true", "1000000000000000000000"})
    void aNumberThatIsNotAnIntegerIsRefusedAndNeverCoerced(String version) throws Exception {
        rename(version)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(UNREADABLE));

        JsonNode unchanged = theGroup();
        assertThat(unchanged.get("name").asText()).isEqualTo("Goa trip");
        assertThat(unchanged.get("version").asLong()).isZero();
    }

    @Test
    void anIntegerIsStillAccepted() throws Exception {
        rename("0").andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));

        assertThat(theGroup().get("name").asText()).isEqualTo("Renamed");
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.5", "100.0", "1e2", "1E2", "\"100\"", "\" 100\"", "true", "[100]", "1000000000000000000000"})
    void aMoneyNumberThatIsNotAnIntegerIsRefusedInEveryRequestThatTakesOneAndNothingIsStored(String number) throws Exception {
        UUID self = selfPerson(sub);
        UUID other = UUID.randomUUID();
        String head = "{\"description\":\"Dinner\",\"paidByPersonId\":\"" + self + "\",\"date\":\"2026-12-22\",";
        String amount = head + "\"amountMinor\":" + number + ",\"splitType\":\"EQUAL\",\"splits\":[{\"personId\":\"" + self + "\"}]}";
        String value = head + "\"amountMinor\":100,\"splitType\":\"EXACT\",\"splits\":[{\"personId\":\"" + self
                + "\",\"value\":" + number + "}]}";
        String payment = "{\"fromPersonId\":\"" + other + "\",\"toPersonId\":\"" + self + "\",\"amountMinor\":" + number
                + ",\"date\":\"2026-12-25\"}";

        for (String body : new String[] {amount, value}) {
            mvc.perform(post(API + "/groups/" + group + "/expenses").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(UNREADABLE));
        }
        mvc.perform(post(API + "/groups/" + group + "/settlements").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content(payment))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(UNREADABLE));

        assertThat(jdbc.sql("SELECT count(*) FROM expenses.expense WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM expenses.settlement WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single()).isZero();
    }
}
