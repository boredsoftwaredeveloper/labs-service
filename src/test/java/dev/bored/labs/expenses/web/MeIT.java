package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;

class MeIT extends AbstractIntegrationTest {

    private static List<String> badBodies() {
        return List.of(
                "{\"label\":\"\",\"defaultCurrency\":\"INR\"}",
                "{\"label\":\"   \",\"defaultCurrency\":\"INR\"}",
                "{\"label\":\"" + "x".repeat(61) + "\",\"defaultCurrency\":\"INR\"}",
                "{\"label\":\"Asha\\u0007\",\"defaultCurrency\":\"INR\"}",
                "{\"defaultCurrency\":\"INR\"}",
                "{\"label\":null,\"defaultCurrency\":\"INR\"}",
                "{\"label\":\"Asha\"}",
                "{\"label\":\"Asha\",\"defaultCurrency\":null}",
                "{\"label\":\"Asha\",\"defaultCurrency\":\"inr\"}",
                "{\"label\":\"Asha\",\"defaultCurrency\":\"ZZZ\"}",
                "{\"label\":\"Asha\",\"defaultCurrency\":\"INRR\"}",
                "not json",
                "");
    }

    @Test
    void theFirstCallCreatesTheLedgerAndTheOwnersOwnPersonLabelledYou() throws Exception {
        UUID sub = UUID.randomUUID();

        JsonNode me = json(mvc.perform(get(API + "/me").with(as(sub))).andExpect(status().isOk()));

        assertThat(me.fieldNames()).toIterable().containsExactlyInAnyOrder("selfPersonId", "label", "defaultCurrency");
        assertThat(me.get("label").asText()).isEqualTo("You");
        assertThat(me.has("defaultCurrency")).as("present, as an explicit null").isTrue();
        assertThat(me.get("defaultCurrency").isNull()).isTrue();
        assertThat(jdbc.sql("SELECT count(*) FROM expenses.ledger_owner WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT public_id FROM expenses.person WHERE owner_sub = :sub AND is_self")
                .param("sub", sub).query(UUID.class).single()).isEqualTo(UUID.fromString(me.get("selfPersonId").asText()));
    }

    @Test
    void askingAgainChangesNothing() throws Exception {
        UUID sub = UUID.randomUUID();
        JsonNode first = json(mvc.perform(get(API + "/me").with(as(sub))));

        JsonNode second = json(mvc.perform(get(API + "/me").with(as(sub))).andExpect(status().isOk()));

        assertThat(second).isEqualTo(first);
        assertThat(jdbc.sql("SELECT count(*) FROM expenses.person WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void thePutReplacesTheLabelAndTheDefaultCurrencyAndTheOwnPersonCarriesTheNewLabel() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID self = UUID.fromString(json(mvc.perform(get(API + "/me").with(as(sub)))).get("selfPersonId").asText());

        mvc.perform(put(API + "/me").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"label\":\"  Asha  \",\"defaultCurrency\":\"INR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.selfPersonId").value(self.toString()))
                .andExpect(jsonPath("$.label").value("Asha"))
                .andExpect(jsonPath("$.defaultCurrency").value("INR"));

        mvc.perform(get(API + "/me").with(as(sub)))
                .andExpect(jsonPath("$.label").value("Asha"))
                .andExpect(jsonPath("$.defaultCurrency").value("INR"));
        mvc.perform(get(API + "/people").with(as(sub)))
                .andExpect(jsonPath("$.items[0].name").value("Asha"))
                .andExpect(jsonPath("$.items[0].isSelf").value(true));
    }

    @Test
    void aPutOnAccountThatNeverCalledBeforeCreatesTheLedgerToo() throws Exception {
        UUID sub = UUID.randomUUID();

        mvc.perform(put(API + "/me").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"label\":\"Asha\",\"defaultCurrency\":\"USD\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("Asha"));

        assertThat(jdbc.sql("SELECT count(*) FROM expenses.person WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single()).isEqualTo(1);
    }

    @ParameterizedTest
    @MethodSource("badBodies")
    void aPutThatBreaksARuleIsA400AndChangesNothing(String body) throws Exception {
        UUID sub = UUID.randomUUID();
        mvc.perform(get(API + "/me").with(as(sub)));

        mvc.perform(put(API + "/me").with(as(sub)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mvc.perform(get(API + "/me").with(as(sub)))
                .andExpect(jsonPath("$.label").value("You"))
                .andExpect(jsonPath("$.defaultCurrency").value(nullValue()));
    }

    @Test
    void theAnswerIsNeverTheAccountsIdentity() throws Exception {
        UUID sub = UUID.randomUUID();

        String body = mvc.perform(get(API + "/me").with(as(sub))).andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(sub.toString());
    }

    @Test
    void withoutATokenItIs401() throws Exception {
        mvc.perform(get(API + "/me")).andExpect(status().isUnauthorized());
        mvc.perform(put(API + "/me").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"label\":\"Asha\",\"defaultCurrency\":\"INR\"}"))
                .andExpect(status().isUnauthorized());
    }
}
