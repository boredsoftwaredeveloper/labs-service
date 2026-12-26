package dev.bored.labs.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

/**
 * Base class of the integration tests: the whole application on its production configuration, against a real
 * PostgreSQL. All subclasses share one cached context, and every test starts with an empty ledger.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
public abstract class AbstractIntegrationTest {

    protected static final String API = "/api/v1/expenses";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcClient jdbc;

    protected LedgerFixtures fx;

    /** Deleting the owners cascades to everything they own, so no test sees another one's rows. */
    @BeforeEach
    void emptyTheLedger() {
        jdbc.sql("DELETE FROM expenses.ledger_owner").update();
        fx = new LedgerFixtures(jdbc);
    }

    protected static JsonNode json(ResultActions result) throws Exception {
        return JSON.readTree(result.andReturn().getResponse().getContentAsString());
    }

    /** Runs the tasks at the same moment, each on a thread of its own, and returns their results in order. */
    protected static <T> List<T> inParallel(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            CountDownLatch ready = new CountDownLatch(tasks.size());
            CountDownLatch go = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return task.call();
                }));
            }
            ready.await();
            go.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    /** Adds a person through the API as this account and returns the person's public id. */
    protected UUID createPerson(UUID sub, String name) throws Exception {
        ResultActions created = mvc.perform(MockMvcRequestBuilders.post(API + "/people").with(Tokens.as(sub))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"))
                .andExpect(MockMvcResultMatchers.status().isCreated());
        return UUID.fromString(json(created).get("id").asText());
    }

    /** Creates a group through the API as this account, with these people besides the owner, and returns its id. */
    protected UUID createGroup(UUID sub, String name, String currency, UUID... people) throws Exception {
        String ids = Arrays.stream(people).map(id -> "\"" + id + "\"").collect(Collectors.joining(","));
        ResultActions created = mvc.perform(MockMvcRequestBuilders.post(API + "/groups").with(Tokens.as(sub))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"currency\":\"" + currency + "\",\"memberIds\":[" + ids + "]}"))
                .andExpect(MockMvcResultMatchers.status().isCreated());
        return UUID.fromString(json(created).get("id").asText());
    }

    /** The public id of this account's own person record (the first call creates the ledger). */
    protected UUID selfPerson(UUID sub) throws Exception {
        ResultActions me = mvc.perform(MockMvcRequestBuilders.get(API + "/me").with(Tokens.as(sub)))
                .andExpect(MockMvcResultMatchers.status().isOk());
        return UUID.fromString(json(me).get("selfPersonId").asText());
    }

    /** Adds an expense through the API as this account and returns the answer. */
    protected JsonNode addExpense(UUID sub, UUID group, String body) throws Exception {
        return json(mvc.perform(MockMvcRequestBuilders.post(API + "/groups/" + group + "/expenses").with(Tokens.as(sub))
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(MockMvcResultMatchers.status().isCreated()));
    }

    /** Records a payment through the API as this account and returns the answer. */
    protected JsonNode addSettlement(UUID sub, UUID group, String body) throws Exception {
        return json(mvc.perform(MockMvcRequestBuilders.post(API + "/groups/" + group + "/settlements").with(Tokens.as(sub))
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(MockMvcResultMatchers.status().isCreated()));
    }
}
