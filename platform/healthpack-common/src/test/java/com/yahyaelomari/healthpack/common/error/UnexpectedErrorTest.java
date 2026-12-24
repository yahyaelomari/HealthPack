package com.yahyaelomari.healthpack.common.error;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** What happens to an exception that no other handler knows. */
class UnexpectedErrorTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new Faulty())
            .setControllerAdvice(new ProblemDetailsAutoConfiguration.ProblemDetailsHandler())
            .build();

    @Test
    void theCallerGetsA500ThatDoesNotSayWhatBroke() throws Exception {
        mockMvc.perform(get("/broken"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(content().string(not(containsString("secret detail"))));
    }

    /** The services' own tests send one to a real PostgreSQL. */
    @Test
    void aCharacterThatTheDatabaseCannotStoreIsTheCallersMistake() throws Exception {
        mockMvc.perform(get("/unstorable"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(containsString("The text contains a character that can't be saved")))
                .andExpect(content().string(not(containsString("secret detail"))));
        mockMvc.perform(get("/other-database-error")).andExpect(status().isInternalServerError());
    }

    @Test
    void aRefusalIsLeftToSpringSecurity() {
        assertThatThrownBy(() -> mockMvc.perform(get("/refused"))).hasRootCauseInstanceOf(AccessDeniedException.class);
    }

    @RestController
    static class Faulty {

        @GetMapping("/broken")
        String broken() {
            throw new IllegalStateException("secret detail");
        }

        @GetMapping("/unstorable")
        String unstorable() {
            throw new IllegalStateException(new SQLException("secret detail", "22021"));
        }

        @GetMapping("/other-database-error")
        String otherDatabaseError() {
            throw new IllegalStateException(new SQLException("secret detail", "23505"));
        }

        @GetMapping("/refused")
        String refused() {
            throw new AccessDeniedException("not yours");
        }
    }
}
