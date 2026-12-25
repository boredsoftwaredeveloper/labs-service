package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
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
    private static final String GROUP_BODY = "{\"name\":\"Hijacked\",\"currency\":\"INR\",\"version\":0}";

    private UUID a;
    private UUID b;
    private UUID personOfA;
    private UUID personOfB;
    private UUID groupOfA;
    private UUID groupOfB;

    /** One request that takes an id of a person. */
    private record PersonCall(String name, Function<UUID, MockHttpServletRequestBuilder> request) {
    }

    /** One request that takes an id of a group. */
    private record GroupCall(String name, Function<UUID, MockHttpServletRequestBuilder> request) {
    }

    /** One request that takes the id of a group and the id of a person. */
    private record MemberCall(String name, BiFunction<UUID, UUID, MockHttpServletRequestBuilder> request) {
    }

    private static List<PersonCall> personCalls() {
        return List.of(
                new PersonCall("PUT /people/{id}", id -> put(API + "/people/" + id)
                        .contentType(MediaType.APPLICATION_JSON).content(BODY)),
                new PersonCall("DELETE /people/{id}", id -> delete(API + "/people/" + id)));
    }

    private static List<GroupCall> groupCalls() {
        return List.of(
                new GroupCall("GET /groups/{id}", id -> get(API + "/groups/" + id)),
                new GroupCall("PUT /groups/{id}", id -> put(API + "/groups/" + id)
                        .contentType(MediaType.APPLICATION_JSON).content(GROUP_BODY)),
                new GroupCall("DELETE /groups/{id}", id -> delete(API + "/groups/" + id)),
                new GroupCall("DELETE /groups/{id}?force=true", id -> delete(API + "/groups/" + id + "?force=true")));
    }

    private static List<MemberCall> memberCalls() {
        return List.of(
                new MemberCall("PUT /groups/{g}/members/{p}", (group, person) ->
                        put(API + "/groups/" + group + "/members/" + person)),
                new MemberCall("DELETE /groups/{g}/members/{p}", (group, person) ->
                        delete(API + "/groups/" + group + "/members/" + person)));
    }

    @BeforeEach
    void twoAccounts() throws Exception {
        a = UUID.randomUUID();
        b = UUID.randomUUID();
        personOfA = createPerson(a, "Asha's friend");
        personOfB = createPerson(b, "Ben's friend");
        groupOfA = createGroup(a, "Secret of A", "INR", personOfA);
        groupOfB = createGroup(b, "Plans of B", "USD", personOfB);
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

    @Test
    void anotherAccountsGroupIsAnsweredExactlyLikeOneThatDoesNotExist() throws Exception {
        for (GroupCall call : groupCalls()) {
            JsonNode foreign = answer(b, call.request().apply(groupOfA));
            JsonNode unknown = answer(b, call.request().apply(UUID.randomUUID()));

            assertThat(foreign).as(call.name()).isEqualTo(unknown);
        }
    }

    @Test
    void aMemberCallWithAnotherAccountsGroupOrPersonIsAnsweredExactlyLikeOneWithUnknownIds() throws Exception {
        for (MemberCall call : memberCalls()) {
            assertThat(answer(b, call.request().apply(groupOfA, personOfB)))
                    .as(call.name() + ": foreign group, own person")
                    .isEqualTo(answer(b, call.request().apply(UUID.randomUUID(), personOfB)));
            assertThat(answer(b, call.request().apply(groupOfA, personOfA)))
                    .as(call.name() + ": foreign group, foreign person")
                    .isEqualTo(answer(b, call.request().apply(UUID.randomUUID(), UUID.randomUUID())));
            assertThat(answer(b, call.request().apply(groupOfB, personOfA)))
                    .as(call.name() + ": own group, foreign person")
                    .isEqualTo(answer(b, call.request().apply(groupOfB, UUID.randomUUID())));
        }
    }

    @Test
    void aGroupCannotBeCreatedWithAnotherAccountsPerson() throws Exception {
        JsonNode foreign = answer(b, post(API + "/groups").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Mine now\",\"currency\":\"INR\",\"memberIds\":[\"" + personOfA + "\"]}"));
        JsonNode unknown = answer(b, post(API + "/groups").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Mine now\",\"currency\":\"INR\",\"memberIds\":[\"" + UUID.randomUUID() + "\"]}"));

        assertThat(foreign).isEqualTo(unknown);
        assertThat(json(mvc.perform(get(API + "/groups").with(as(b)))).get("items")).hasSize(1);
    }

    @Test
    void theOwnersGroupAndItsMembersAreUntouchedByTheOthersAttempts() throws Exception {
        for (GroupCall call : groupCalls()) {
            answer(b, call.request().apply(groupOfA));
        }
        for (MemberCall call : memberCalls()) {
            answer(b, call.request().apply(groupOfA, personOfB));
            answer(b, call.request().apply(groupOfA, personOfA));
        }

        JsonNode group = json(mvc.perform(get(API + "/groups/" + groupOfA).with(as(a))).andExpect(status().isOk()));
        assertThat(group.get("name").asText()).isEqualTo("Secret of A");
        assertThat(group.get("version").asLong()).isZero();
        assertThat(group.get("members")).hasSize(2);
    }

    @Test
    void theGroupListsTheOverviewAndTheBalancesNeverShowAnotherAccountsData() throws Exception {
        String groupsOfB = json(mvc.perform(get(API + "/groups").with(as(b)))).toString();
        String overviewOfB = json(mvc.perform(get(API + "/overview").with(as(b)))).toString();
        String balancesOfB = json(mvc.perform(get(API + "/people/balances").with(as(b)))).toString();

        assertThat(groupsOfB).contains("Plans of B").doesNotContain("Secret of A").doesNotContain(groupOfA.toString());
        assertThat(overviewOfB).contains("Plans of B").doesNotContain("Secret of A").doesNotContain(groupOfA.toString());
        assertThat(balancesOfB).doesNotContain(personOfA.toString());
        assertThat(json(mvc.perform(get(API + "/groups/" + groupOfB).with(as(b)))).toString())
                .doesNotContain(personOfA.toString());
    }
}
