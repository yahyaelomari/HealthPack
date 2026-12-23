package com.yahyaelomari.healthpack.common.error;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

class ProblemDetailsAutoConfigurationTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new Things())
            .setControllerAdvice(new ProblemDetailsAutoConfiguration.ProblemDetailsHandler())
            .build();

    @Test
    void aServiceExceptionKeepsItsStatusAndDetail() throws Exception {
        mockMvc.perform(get("/things"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("Thing 7 is taken"));
    }

    @Test
    void unreadableJsonIsA400AndDoesNotEchoTheParserError() throws Exception {
        mockMvc.perform(post("/things").contentType("application/json").content("{nope"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(content().string(containsString("Failed to read request")));
    }

    @Test
    void anUnexpectedErrorIsA500ThatDoesNotSayWhatBroke() throws Exception {
        mockMvc.perform(get("/things/broken"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(content().string(not(containsString("secret detail"))));
    }

    @Test
    void aRefusalIsLeftToSpringSecurity() {
        assertThatThrownBy(() -> mockMvc.perform(get("/things/refused")))
                .hasRootCauseInstanceOf(AccessDeniedException.class);
    }

    @RestController
    static class Things {

        record Thing(String name) {}

        @GetMapping("/things")
        String taken() {
            throw new ThingTakenException();
        }

        @GetMapping("/things/broken")
        String broken() {
            throw new IllegalStateException("secret detail");
        }

        @GetMapping("/things/refused")
        String refused() {
            throw new AccessDeniedException("not yours");
        }

        @PostMapping("/things")
        String create(@RequestBody Thing thing) {
            return thing.name();
        }
    }

    static class ThingTakenException extends ProblemException {
        ThingTakenException() {
            super(HttpStatus.CONFLICT, "Thing 7 is taken");
        }
    }
}
