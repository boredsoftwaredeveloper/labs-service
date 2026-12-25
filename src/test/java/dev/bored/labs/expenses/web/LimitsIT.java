package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.bored.labs.support.AbstractIntegrationTest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** The limits of an account hold, also when several requests of the same account arrive at once. */
class LimitsIT extends AbstractIntegrationTest {

    private int statusOfCreatingAPerson(UUID sub) throws Exception {
        return mvc.perform(post(API + "/people").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"One more\"}"))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void anAccountOneBelowThePeopleLimitGetsExactlyOneMoreWhenFourRequestsRace() throws Exception {
        UUID sub = UUID.randomUUID();
        mvc.perform(get(API + "/me").with(as(sub)));
        jdbc.sql("INSERT INTO expenses.person (owner_sub, name) SELECT :sub, 'Person ' || n FROM generate_series(1, 198) n")
                .param("sub", sub).update();
        assertThat(count("person", sub)).isEqualTo(199);

        List<Callable<Integer>> races = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            races.add(() -> statusOfCreatingAPerson(sub));
        }
        List<Integer> statuses = inParallel(races);
        Collections.sort(statuses);

        assertThat(statuses).containsExactly(201, 409, 409, 409);
        assertThat(count("person", sub)).isEqualTo(200);
    }

    @Test
    void theRefusalAtThePeopleLimitSaysWhichLimit() throws Exception {
        UUID sub = UUID.randomUUID();
        mvc.perform(get(API + "/me").with(as(sub)));
        jdbc.sql("INSERT INTO expenses.person (owner_sub, name) SELECT :sub, 'Person ' || n FROM generate_series(1, 199) n")
                .param("sub", sub).update();

        mvc.perform(post(API + "/people").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"One more\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The account already holds 200 people."));
        assertThat(count("person", sub)).isEqualTo(200);
    }

    @Test
    void aBodyOfExactlyTheLimitIsAcceptedAndOneByteMoreIsRefused() throws Exception {
        UUID sub = UUID.randomUUID();
        String head = "{\"name\":\"Ben\",\"padding\":\"";
        String tail = "\"}";
        String atTheLimit = head + "x".repeat(16_384 - head.length() - tail.length()) + tail;
        assertThat(atTheLimit.getBytes(StandardCharsets.UTF_8)).hasSize(16_384);

        mvc.perform(post(API + "/people").with(as(sub)).contentType(MediaType.APPLICATION_JSON).content(atTheLimit))
                .andExpect(status().isCreated());
        mvc.perform(post(API + "/people").with(as(sub)).contentType(MediaType.APPLICATION_JSON).content(atTheLimit + " "))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message").value("The request is too large."));
        assertThat(count("person", sub)).isEqualTo(2);
    }

    private long count(String table, UUID sub) {
        return jdbc.sql("SELECT count(*) FROM expenses." + table + " WHERE owner_sub = :sub").param("sub", sub)
                .query(Long.class).single();
    }

    @Test
    void anAccountOneBelowTheGroupLimitGetsExactlyOneMoreWhenFourRequestsRace() throws Exception {
        UUID sub = UUID.randomUUID();
        mvc.perform(get(API + "/me").with(as(sub)));
        jdbc.sql("INSERT INTO expenses.expense_group (owner_sub, name, currency) "
                        + "SELECT :sub, 'Group ' || n, 'INR' FROM generate_series(1, 49) n")
                .param("sub", sub).update();

        List<Callable<Integer>> races = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            races.add(() -> mvc.perform(post(API + "/groups").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\":\"One more\",\"currency\":\"INR\"}")).andReturn().getResponse().getStatus());
        }
        List<Integer> statuses = inParallel(races);
        Collections.sort(statuses);

        assertThat(statuses).containsExactly(201, 409, 409, 409);
        assertThat(count("expense_group", sub)).isEqualTo(50);
        mvc.perform(post(API + "/groups").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"One more\",\"currency\":\"INR\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The account already holds 50 groups."));
    }

    @Test
    void aGroupOneBelowTheMemberLimitGetsExactlyOneMoreWhenEightRequestsRace() throws Exception {
        UUID sub = UUID.randomUUID();
        UUID group = createGroup(sub, "Big", "INR");
        long groupId = fx.internalId("expense_group", group);
        for (int i = 1; i <= 28; i++) {
            fx.member(sub, groupId, fx.person(sub, "Friend " + i));
        }
        List<Callable<Integer>> races = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            UUID person = createPerson(sub, "Newcomer " + i);
            races.add(() -> mvc.perform(put(API + "/groups/" + group + "/members/" + person).with(as(sub)))
                    .andReturn().getResponse().getStatus());
        }

        List<Integer> statuses = inParallel(races);
        Collections.sort(statuses);

        assertThat(statuses).containsExactly(200, 409, 409, 409, 409, 409, 409, 409);
        assertThat(count("group_member", sub)).isEqualTo(30);
    }

    @Test
    void aGroupCanBeCreatedWithTwentyNinePeopleBesidesTheOwner() throws Exception {
        UUID sub = UUID.randomUUID();
        mvc.perform(get(API + "/me").with(as(sub)));
        List<String> ids = new ArrayList<>();
        for (int i = 1; i <= 29; i++) {
            ids.add("\"" + fx.publicId("person", fx.person(sub, "Friend " + i)) + "\"");
        }

        mvc.perform(post(API + "/groups").with(as(sub)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Everyone\",\"currency\":\"INR\",\"memberIds\":[" + String.join(",", ids) + "]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberCount").value(30));
        assertThat(count("group_member", sub)).isEqualTo(30);
    }
}
