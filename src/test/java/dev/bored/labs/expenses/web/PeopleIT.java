package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import dev.bored.labs.expenses.logic.Cursor;
import dev.bored.labs.support.AbstractIntegrationTest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class PeopleIT extends AbstractIntegrationTest {

    private UUID sub;

    private static List<String> badBodies() {
        return List.of(
                "{\"name\":\"\"}",
                "{\"name\":\"   \"}",
                "{\"name\":\"" + "x".repeat(61) + "\"}",
                "{\"name\":\"Be\\u0007n\"}",
                "{\"name\":null}",
                "{}",
                "{\"name\":\"Ben\",\"email\":\"\"}",
                "{\"name\":\"Ben\",\"email\":\"ben\"}",
                "{\"name\":\"Ben\",\"email\":\"ben@@example.com\"}",
                "{\"name\":\"Ben\",\"email\":\"" + "a".repeat(250) + "@b.co\"}",
                "{\"name\":{\"first\":\"Ben\"}}",
                "[]",
                "not json",
                "");
    }

    @BeforeEach
    void anAccount() {
        sub = UUID.randomUUID();
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(post(API + "/people").with(as(sub)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions update(UUID id, String body) throws Exception {
        return mvc.perform(put(API + "/people/" + id).with(as(sub)).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions list(String query) throws Exception {
        return mvc.perform(get(API + "/people" + query).with(as(sub)));
    }

    private String storedEmail(UUID person) {
        return jdbc.sql("SELECT email FROM expenses.person WHERE public_id = :id").param("id", person)
                .query(String.class).optional().orElse(null);
    }

    @Test
    void aNewAccountSeesOnlyItsOwnPersonAndTheCursorIsAnExplicitNull() throws Exception {
        JsonNode page = json(list("").andExpect(status().isOk()));

        assertThat(page.get("items")).hasSize(1);
        assertThat(page.get("items").get(0).get("name").asText()).isEqualTo("You");
        assertThat(page.get("items").get(0).get("isSelf").asBoolean()).isTrue();
        assertThat(page.get("items").get(0).has("emailMasked")).isFalse();
        assertThat(page.has("nextBefore")).as("present, as an explicit null").isTrue();
        assertThat(page.get("nextBefore").isNull()).isTrue();
    }

    @Test
    void aNewPersonIsCreatedWithOnlyAMaskedEmailInTheAnswer() throws Exception {
        ResultActions created = create("{\"name\":\"  Ben  \",\"email\":\"BEN@Example.com\"}");

        created.andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Ben"))
                .andExpect(jsonPath("$.emailMasked").value("b***@example.com"))
                .andExpect(jsonPath("$.isSelf").value(false));
        String body = created.andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(json(created).get("id").asText());

        assertThat(body).doesNotContainIgnoringCase("ben@example.com");
        assertThat(storedEmail(id)).isEqualTo("ben@example.com");
        assertThat(json(list("")).get("items").get(0).get("emailMasked").asText()).isEqualTo("b***@example.com");
    }

    @Test
    void aPersonWithoutAnEmailHasNoMaskedEmailProperty() throws Exception {
        JsonNode person = json(create("{\"name\":\"Chen\"}").andExpect(status().isCreated()));

        assertThat(person.fieldNames()).toIterable().containsExactlyInAnyOrder("id", "name", "isSelf");
    }

    @Test
    void theClientCannotChooseWhoIsTheOwnerOrTheIds() throws Exception {
        UUID chosen = UUID.randomUUID();

        JsonNode person = json(create("{\"name\":\"Ben\",\"isSelf\":true,\"id\":\"" + chosen + "\"}")
                .andExpect(status().isCreated()));

        assertThat(person.get("isSelf").asBoolean()).isFalse();
        assertThat(person.get("id").asText()).isNotEqualTo(chosen.toString());
        assertThat(jdbc.sql("SELECT count(*) FROM expenses.person WHERE owner_sub = :sub AND is_self")
                .param("sub", sub).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void thePeopleAreListedNewestFirstWithTheOwnRecordLast() throws Exception {
        createPerson(sub, "Ben");
        createPerson(sub, "Chen");

        JsonNode items = json(list("")).get("items");

        List<String> names = new ArrayList<>();
        items.forEach(item -> names.add(item.get("name").asText()));
        assertThat(names).containsExactly("Chen", "Ben", "You");
    }

    @Test
    void aListIsPagedByLimitAndBeforeWithoutGapsOrRepeats() throws Exception {
        for (int i = 1; i <= 5; i++) {
            createPerson(sub, "Person " + i);
        }

        JsonNode first = json(list("?limit=4").andExpect(status().isOk()));
        String cursor = first.get("nextBefore").asText();
        JsonNode second = json(list("?limit=4&before=" + cursor).andExpect(status().isOk()));

        assertThat(first.get("items")).hasSize(4);
        assertThat(cursor).isNotBlank();
        assertThat(second.get("items")).hasSize(2);
        assertThat(second.has("nextBefore")).isTrue();
        assertThat(second.get("nextBefore").isNull()).isTrue();
        Set<String> ids = new HashSet<>();
        List<String> names = new ArrayList<>();
        for (JsonNode page : List.of(first, second)) {
            page.get("items").forEach(item -> {
                ids.add(item.get("id").asText());
                names.add(item.get("name").asText());
            });
        }
        assertThat(ids).hasSize(6);
        assertThat(names).containsExactly("Person 5", "Person 4", "Person 3", "Person 2", "Person 1", "You");
    }

    @Test
    void theLimitIsCappedIntoRangeNeverRejected() throws Exception {
        createPerson(sub, "Ben");
        createPerson(sub, "Chen");

        assertThat(json(list("?limit=0")).get("items")).hasSize(1);
        assertThat(json(list("?limit=-3")).get("items")).hasSize(1);
        assertThat(json(list("?limit=1000")).get("items")).hasSize(3);
        assertThat(json(list("?limit=2")).get("nextBefore").isNull()).isFalse();
    }

    @Test
    void aCursorOrLimitThatCannotBeReadIsA400() throws Exception {
        list("?before=garbage").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("That page cursor isn't valid."));
        list("?before=").andExpect(status().isBadRequest());
        list("?limit=many").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("That value isn't valid."));
    }

    @Test
    void aLaterPageOfANewAccountIsEmptyWithoutCreatingAnything() throws Exception {
        list("?before=" + Cursor.encode(5)).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());

        assertThat(jdbc.sql("SELECT count(*) FROM expenses.ledger_owner WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single()).isZero();
    }

    @Test
    void anUpdateKeepsRemovesOrReplacesTheEmailAsTheBodySays() throws Exception {
        UUID ben = UUID.fromString(json(create("{\"name\":\"Ben\",\"email\":\"ben@example.com\"}")).get("id").asText());

        update(ben, "{\"name\":\"Ben K\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ben.toString()))
                .andExpect(jsonPath("$.name").value("Ben K"))
                .andExpect(jsonPath("$.emailMasked").value("b***@example.com"));
        assertThat(storedEmail(ben)).isEqualTo("ben@example.com");

        update(ben, "{\"name\":\"Ben K\",\"email\":\"New@Example.org\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.emailMasked").value("n***@example.org"));
        assertThat(storedEmail(ben)).isEqualTo("new@example.org");

        update(ben, "{\"name\":\"Ben K\",\"email\":null}").andExpect(status().isOk())
                .andExpect(jsonPath("$.emailMasked").doesNotExist());
        assertThat(storedEmail(ben)).isNull();

        update(ben, "{\"name\":\"Ben K\"}").andExpect(jsonPath("$.emailMasked").doesNotExist());
    }

    @Test
    void theOwnRecordIsChangedWithPutMeSoUpdatingItIsA409() throws Exception {
        UUID self = UUID.fromString(json(mvc.perform(get(API + "/me").with(as(sub)))).get("selfPersonId").asText());

        update(self, "{\"name\":\"Someone else\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The id is the owner's own record. Use PUT /me."));

        mvc.perform(get(API + "/me").with(as(sub))).andExpect(jsonPath("$.label").value("You"));
    }

    @Test
    void anUnknownPersonIsA404ForUpdateAndDelete() throws Exception {
        mvc.perform(get(API + "/me").with(as(sub)));

        update(UUID.randomUUID(), "{\"name\":\"Ben\"}").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("That person does not exist."));
        mvc.perform(delete(API + "/people/" + UUID.randomUUID()).with(as(sub))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("That person does not exist."));
    }

    @Test
    void aBadIdInThePathIsA400() throws Exception {
        mvc.perform(put(API + "/people/not-a-uuid").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ben\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("That id isn't valid."));
        mvc.perform(delete(API + "/people/123").with(as(sub))).andExpect(status().isBadRequest());
    }

    @Test
    void aDeletedPersonIsGoneFromTheList() throws Exception {
        UUID ben = createPerson(sub, "Ben");

        mvc.perform(delete(API + "/people/" + ben).with(as(sub))).andExpect(status().isNoContent());

        assertThat(json(list("")).get("items")).hasSize(1);
        mvc.perform(delete(API + "/people/" + ben).with(as(sub))).andExpect(status().isNotFound());
    }

    @Test
    void theOwnRecordCannotBeDeleted() throws Exception {
        UUID self = UUID.fromString(json(mvc.perform(get(API + "/me").with(as(sub)))).get("selfPersonId").asText());

        mvc.perform(delete(API + "/people/" + self).with(as(sub))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The id is the owner's own record. It cannot be deleted."));
    }

    @Test
    void aPersonInAGroupCannotBeDeletedUntilTheyLeaveIt() throws Exception {
        UUID ben = createPerson(sub, "Ben");
        long benId = jdbc.sql("SELECT id FROM expenses.person WHERE public_id = :id").param("id", ben)
                .query(Long.class).single();
        long group = fx.group(sub, "Goa trip", "INR");
        fx.member(sub, group, benId);

        mvc.perform(delete(API + "/people/" + ben).with(as(sub))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("The person is still in a group. Remove them from the groups first."));

        jdbc.sql("DELETE FROM expenses.group_member WHERE person_id = :id").param("id", benId).update();
        mvc.perform(delete(API + "/people/" + ben).with(as(sub))).andExpect(status().isNoContent());
    }

    @ParameterizedTest
    @MethodSource("badBodies")
    void aBodyThatBreaksARuleIsA400ForCreateAndUpdate(String body) throws Exception {
        UUID ben = createPerson(sub, "Ben");

        create(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
        update(ben, body).andExpect(status().isBadRequest());

        assertThat(json(list("")).get("items")).hasSize(2);
        assertThat(json(list("")).get("items").get(0).get("name").asText()).isEqualTo("Ben");
    }

    @Test
    void theErrorOfABadBodyNeverRepeatsWhatWasSent() throws Exception {
        String response = create("{\"name\":\"" + "secret-name-".repeat(10) + "\",\"email\":\"secret@mail\"}")
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();

        assertThat(response).doesNotContain("secret");
    }

    @Test
    void withoutATokenEverythingIs401() throws Exception {
        mvc.perform(get(API + "/people")).andExpect(status().isUnauthorized());
        mvc.perform(post(API + "/people").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ben\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(put(API + "/people/" + UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ben\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete(API + "/people/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
    }

    @Test
    void theNextBeforeOfALastPageIsNullNotMissing() throws Exception {
        createPerson(sub, "Ben");

        mvc.perform(get(API + "/people").with(as(sub)).param("limit", "50"))
                .andExpect(jsonPath("$.nextBefore").value(nullValue()));
    }
}
