package com.yahyaelomari.healthpack.patient.api;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.patient.support.AbstractIntegrationTest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** It is 0:19 on 5 January in Paris, and still 4 January in UTC, which is what the server's own clock says. */
@SpringBootTest
@AutoConfigureMockMvc
class JustAfterMidnightTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void whoDiedTodayCanBeRecordedAndTomorrowIsStillTheFuture() throws Exception {
        String patient = JsonPath.read(
                register("2069-01-05")
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.age").value(30)) // the birthday is today
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.id");

        recordDeath(patient, "2099-01-06").andExpect(status().isBadRequest());
        recordDeath(patient, "2099-01-05")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deceasedDate").value("2099-01-05"));
    }

    @Test
    void whoWasBornYesterdayCanBeRegisteredAndTodayIsNotInThePast() throws Exception {
        register("2099-01-04")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.age").value(0));
        register("2099-01-05").andExpect(status().isBadRequest());
    }

    private ResultActions register(String birthDate) throws Exception {
        return send("ADMIN", "/api/v1/patients", """
                {"firstName": "Invented", "lastName": "Midnight", "birthDate": "%s", "gender": "FEMALE",
                 "contact": {"email": "midnight@example.test"}}
                """.formatted(birthDate));
    }

    private ResultActions recordDeath(String patient, String date) throws Exception {
        return send(
                "PRACTITIONER", "/api/v1/patients/" + patient + "/record-death", "{\"dateOfDeath\": \"" + date + "\"}");
    }

    private ResultActions send(String role, String address, String body) throws Exception {
        return mockMvc.perform(post(address)
                .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)))
                .contentType("application/json")
                .content(body));
    }

    @TestConfiguration
    static class At019 {

        @Bean
        @Primary
        Clock justAfterMidnight() {
            return Clock.fixed(Instant.parse("2099-01-04T23:19:00Z"), ZoneId.of("Europe/Paris"));
        }
    }
}
