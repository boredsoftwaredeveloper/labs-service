package dev.bored.labs;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The secured skeleton end to end: the application starts, health is public, reads are open, and every write needs a
 * valid token.
 */
@SpringBootTest
@AutoConfigureMockMvc
class LabsServiceApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void healthIsPublic() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void readsAreOpenSoAnUnknownOneIsNotFoundRatherThanUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/apps")).andExpect(status().isNotFound());
    }

    @Test
    void writesWithoutATokenAreUnauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/apps").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void writesWithAnInvalidTokenAreUnauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/apps")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }
}
