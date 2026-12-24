package com.yahyaelomari.healthpack.common.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

class StrictPagingTest {

    @RestController
    static class Demo {
        @GetMapping("/paged")
        String paged(Pageable pageable) {
            return "ok";
        }

        @GetMapping("/plain")
        String plain(@RequestParam(required = false) String sort) {
            return "ok";
        }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Demo())
            .setCustomArgumentResolvers(new PageableHandlerMethodArgumentResolver())
            .addInterceptors(new StrictPaging(100))
            .setControllerAdvice(new StrictPagingAutoConfiguration.StrictPagingErrors())
            .build();

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "page=0&size=20&sort=lastName",
                "page=3&size=100&sort=lastName,desc",
                "page=21474835&size=100",
                "sort=createdAt,ASC&sort=id",
                "sort=address.city",
                "''"
            })
    void wellFormedPagingPasses(String query) throws Exception {
        mvc.perform(withQuery("/paged", query)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "page=0 AND 1=1 --",
                "page=-1",
                "page=21474836",
                "page=99999999999",
                "size=0",
                "size=101",
                "size=abc",
                "sort='",
                "sort=http://www.example.com/",
                "sort=name,sideways",
                "sort=a,asc,desc",
                "sort=%n%s"
            })
    void malformedPagingIs400(String query) throws Exception {
        mvc.perform(withQuery("/paged", query))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void endpointsWithoutPageableAreLeftAlone() throws Exception {
        mvc.perform(withQuery("/plain", "sort='")).andExpect(status().isOk());
    }

    // Raw parameter values, exactly as an attacker would send them (no URL template expansion)
    private static MockHttpServletRequestBuilder withQuery(String path, String query) {
        MockHttpServletRequestBuilder request = get(path);
        for (String pair : query.split("&")) {
            if (!pair.isEmpty()) {
                int eq = pair.indexOf('=');
                request.param(pair.substring(0, eq), pair.substring(eq + 1));
            }
        }
        return request;
    }
}
