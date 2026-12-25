package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Two accounts, every request that takes an id: another account's id is answered exactly like an id that does not
 * exist, and nothing of the other account is ever listed or changed.
 */
class IdorIT extends AbstractIntegrationTest {

    private static final String BODY = "{\"name\":\"Hijacked\"}";

    private UUID a;
    private UUID b;
    private UUID personOfA;

    /** One request that takes an id of a person. */
    private record PersonCall(String name, Function<UUID, MockHttpServletRequestBuilder> request) {
    }

    private static List<PersonCall> personCalls() {
        return List.of(
                new PersonCall("PUT /people/{id}", id -> put(API + "/people/" + id)
                        .contentType(MediaType.APPLICATION_JSON).content(BODY)),
                new PersonCall("DELETE /people/{id}", id -> delete(API + "/people/" + id)));
    }

    @BeforeEach
    void twoAccounts() throws Exception {
        a = UUID.randomUUID();
        b = UUID.randomUUID();
        personOfA = createPerson(a, "Asha's friend");
        createPerson(b, "Ben's friend");
    }

    /** The answer without what legitimately differs between two requests: the time and the path. */
    private JsonNode answer(UUID asking, MockHttpServletRequestBuilder request) throws Exception {
        JsonNode body = json(mvc.perform(request.with(as(asking))).andExpect(status().isNotFound()));
        ((ObjectNode) body).remove(List.of("timestamp", "path"));
        return body;
    }

    @Test
    void anotherAccountsPersonIsAnsweredExactlyLikeOneThatDoesNotExist() throws Exception {
        for (PersonCall call : personCalls()) {
            JsonNode foreign = answer(b, call.request().apply(personOfA));
            JsonNode unknown = answer(b, call.request().apply(UUID.randomUUID()));

            assertThat(foreign).as(call.name()).isEqualTo(unknown);
        }
    }

    @Test
    void theRealOwnerStillReachesItsPersonAndNothingOfItWasChangedByTheOthersAttempts() throws Exception {
        for (PersonCall call : personCalls()) {
            answer(b, call.request().apply(personOfA));
        }

        assertThat(json(mvc.perform(get(API + "/people").with(as(a)))).get("items").toString())
                .contains("Asha's friend").doesNotContain("Hijacked");
        mvc.perform(put(API + "/people/" + personOfA).with(as(a)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Renamed by the owner\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void aListNeverContainsAnotherAccountsPeople() throws Exception {
        JsonNode listOfA = json(mvc.perform(get(API + "/people").with(as(a)))).get("items");
        JsonNode listOfB = json(mvc.perform(get(API + "/people").with(as(b)))).get("items");

        assertThat(listOfA.toString()).contains("Asha's friend").doesNotContain("Ben's friend");
        assertThat(listOfB.toString()).contains("Ben's friend").doesNotContain("Asha's friend");
        assertThat(ids(listOfA)).isNotEmpty().doesNotContainAnyElementsOf(ids(listOfB));
    }

    private static List<String> ids(JsonNode items) {
        List<String> ids = new ArrayList<>();
        items.forEach(item -> ids.add(item.get("id").asText()));
        return ids;
    }

    @Test
    void anAccountsOwnRecordIsItsOwn() throws Exception {
        UUID selfOfA = UUID.fromString(json(mvc.perform(get(API + "/me").with(as(a)))).get("selfPersonId").asText());

        answer(b, put(API + "/people/" + selfOfA).contentType(MediaType.APPLICATION_JSON).content(BODY));
        answer(b, delete(API + "/people/" + selfOfA));
    }
}
