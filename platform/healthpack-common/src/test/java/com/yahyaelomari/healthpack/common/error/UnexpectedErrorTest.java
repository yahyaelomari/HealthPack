package com.yahyaelomari.healthpack.common.error;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

        @GetMapping("/refused")
        String refused() {
            throw new AccessDeniedException("not yours");
        }
    }
}
