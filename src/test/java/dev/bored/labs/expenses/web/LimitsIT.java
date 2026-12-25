package dev.bored.labs.expenses.web;

import static dev.bored.labs.support.Tokens.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
}
