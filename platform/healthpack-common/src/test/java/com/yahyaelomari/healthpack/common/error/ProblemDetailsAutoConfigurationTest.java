package com.yahyaelomari.healthpack.common.error;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.data.core.TypeInformation;
import org.springframework.http.HttpStatus;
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
    void everyInvalidFieldIsNamedInAFixedOrder() throws Exception {
        mockMvc.perform(post("/things").contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("name: is missing, size: is missing"));
    }

    @Test
    void anUnknownSortFieldIsA400() throws Exception {
        mockMvc.perform(get("/things/sorted"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown sort field"));
    }

    @Test
    void aBrokenQueryStringIsA400AndIsNotEchoed() throws Exception {
        mockMvc.perform(get("/things/unreadable"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The request parameters can't be read"));
    }

    @Test
    void twoChangesAtTheSameMomentAreAConflictForTheSecondOne() throws Exception {
        mockMvc.perform(get("/things/changed"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail")
                        .value("This was changed by someone else in the meantime. Please look at it again"));
    }

    @RestController
    static class Things {

        record Thing(
                @NotNull(message = "is missing") String name,
                @NotNull(message = "is missing") Integer size) {}

        @GetMapping("/things/sorted")
        String sorted() {
            throw new PropertyReferenceException("colour", TypeInformation.of(Thing.class), List.of());
        }

        @GetMapping("/things/unreadable")
        String unreadable() {
            throw new InvalidParameterException("Invalid chunk with a value of [=] ignored");
        }

        @GetMapping("/things/changed")
        String changed() {
            throw new OptimisticLockingFailureException("Row was updated or deleted by another transaction: Thing#7");
        }

        @GetMapping("/things")
        String taken() {
            throw new ThingTakenException();
        }

        @PostMapping("/things")
        String create(@Valid @RequestBody Thing thing) {
            return thing.name();
        }
    }

    static class ThingTakenException extends ProblemException {
        ThingTakenException() {
            super(HttpStatus.CONFLICT, "Thing 7 is taken");
        }
    }
}
