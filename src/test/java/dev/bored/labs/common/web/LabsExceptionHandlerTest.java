package dev.bored.labs.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.bored.common.exception.CommonExceptionHandler;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@link LabsExceptionHandler} next to common-lib's handler, whose catch-all would otherwise turn these failures into a
 * 500. The advice are registered in the wrong order on purpose: the {@code @Order} has to win.
 */
class LabsExceptionHandlerTest {

    @RestController
    static class Probe {

        @GetMapping("/id/{id}")
        String id(@PathVariable UUID id) {
            return id.toString();
        }

        @GetMapping("/page")
        String page(@RequestParam int limit) {
            return "ok";
        }

        @PostMapping("/body")
        Map<String, UUID> body(@RequestBody Map<String, UUID> body) {
            return body;
        }

        @GetMapping("/stale")
        void stale() {
            throw new ObjectOptimisticLockingFailureException("probe", null);
        }

        @GetMapping("/lock")
        void lock() {
            throw new CannotAcquireLockException("probe");
        }

        @GetMapping("/pessimistic")
        void pessimistic() {
            throw new PessimisticLockingFailureException("probe");
        }

        @GetMapping("/conflict")
        void conflict() {
            throw new ConflictException("The probe says no.");
        }

        @GetMapping("/boom")
        void boom() {
            throw new IllegalStateException("kaboom");
        }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Probe())
            .setControllerAdvice(new CommonExceptionHandler(), new LabsExceptionHandler())
            .build();

    @Test
    void aPathVariableThatIsNotAnIdIsAFixedBadRequest() throws Exception {
        mvc.perform(get("/id/not-an-id"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("That id isn't valid."))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.path").value("/id/not-an-id"));

        mvc.perform(get("/id/{id}", UUID.randomUUID())).andExpect(status().isOk());
    }

    @Test
    void aRequestParameterOfTheWrongTypeIsAFixedBadRequest() throws Exception {
        mvc.perform(get("/page").param("limit", "many"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("That value isn't valid."));
    }

    @Test
    void aBodyThatCannotBeReadIsAFixedBadRequestThatDoesNotQuoteTheBody() throws Exception {
        String response = mvc.perform(post("/body").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"ben@example.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The request couldn't be read. Check the values and try again."))
                .andReturn().getResponse().getContentAsString();

        assertThat(response).doesNotContain("ben@example.com");
    }

    @Test
    void aLostOptimisticLockIsAConflict() throws Exception {
        mvc.perform(get("/stale"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("This was changed after you read it. Reload and try again."));
    }

    @Test
    void aLockThatIsNotAvailableIsAConflict() throws Exception {
        for (String path : new String[] {"/lock", "/pessimistic"}) {
            mvc.perform(get(path))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("Another change is in progress. Try again."));
        }
    }

    @Test
    void commonLibStillAnswersConflictsAndEverythingElse() throws Exception {
        mvc.perform(get("/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The probe says no."));
        mvc.perform(get("/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"));
    }
}
