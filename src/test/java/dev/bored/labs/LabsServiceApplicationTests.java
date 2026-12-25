package dev.bored.labs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.bored.labs.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.boot.actuate.health.Status;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * The secured skeleton end to end, on a real PostgreSQL: the application starts, health is public and includes the
 * database, reads are open, and every write needs a valid token.
 */
class LabsServiceApplicationTests extends AbstractIntegrationTest {

    @Autowired
    private HealthEndpoint health;

    @Test
    void healthIsPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void theDatabaseIsPartOfTheHealthAndIsUp() {
        assertThat(health.healthForPath("db").getStatus()).isEqualTo(Status.UP);
    }

    @Test
    void readsAreOpenSoAnUnknownOneIsNotFoundRatherThanUnauthorized() throws Exception {
        mvc.perform(get("/api/v1/apps")).andExpect(status().isNotFound());
    }

    @Test
    void writesWithoutATokenAreUnauthorized() throws Exception {
        mvc.perform(post("/api/v1/apps").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void writesWithAnInvalidTokenAreUnauthorized() throws Exception {
        mvc.perform(post("/api/v1/apps")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }
}
