package com.yahyaelomari.healthpack.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.Filter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/** The rules every REST service shares, on a service that has one rule of its own: /things is for patients. */
@SpringJUnitWebConfig(ServiceSecurityTest.OneRuleService.class)
class ServiceSecurityTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({ServletJwtRoleConverterAutoConfiguration.class, AnswersEverything.class})
    static class OneRuleService {

        @Bean
        SecurityFilterChain rules(HttpSecurity http) throws Exception {
            return ServiceSecurity.build(
                    http, requests -> requests.requestMatchers("/things").hasRole(Roles.PATIENT));
        }

        // The token's text is the role it carries
        @Bean
        JwtDecoder jwtDecoder() {
            return token -> Jwt.withTokenValue(token)
                    .header("alg", "none")
                    .subject("someone")
                    .claim("realm_access", Map.of("roles", List.of(token)))
                    .build();
        }
    }

    /** So that a request which gets past security is always a 200. */
    @RestController
    static class AnswersEverything {
        @GetMapping("/**")
        String ok() {
            return "ok";
        }
    }

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void withTheRealFilterChain() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
    }

    @Test
    void healthAndApiDocsNeedNoToken() throws Exception {
        assertThat(statusOf("/actuator/health/liveness", null)).isEqualTo(200);
        assertThat(statusOf("/actuator/health/readiness", null)).isEqualTo(200);
        assertThat(statusOf("/v3/api-docs", null)).isEqualTo(200);
        assertThat(statusOf("/swagger-ui/index.html", null)).isEqualTo(200);
    }

    @Test
    void theServicesOwnRuleDecidesAboutItsPaths() throws Exception {
        assertThat(statusOf("/things", null)).isEqualTo(401);
        assertThat(statusOf("/things", Roles.PATIENT)).isEqualTo(200);
        assertThat(statusOf("/things", Roles.PRACTITIONER)).isEqualTo(403);
    }

    @Test
    void theOtherActuatorPagesAreForAdmins() throws Exception {
        assertThat(statusOf("/actuator/health", null)).isEqualTo(401);
        assertThat(statusOf("/actuator/health", Roles.ADMIN)).isEqualTo(200);
        assertThat(statusOf("/actuator/metrics", null)).isEqualTo(401);
        assertThat(statusOf("/actuator/metrics", Roles.PATIENT)).isEqualTo(403);
        assertThat(statusOf("/actuator/metrics", Roles.ADMIN)).isEqualTo(200);
    }

    @Test
    void aPathWithoutARuleIsClosedToEveryone() throws Exception {
        for (String role : List.of(Roles.PATIENT, Roles.PRACTITIONER, Roles.ADMIN, Roles.SERVICE)) {
            assertThat(statusOf("/forgotten", role)).as(role).isEqualTo(403);
        }
    }

    @Test
    void noSessionIsKept() throws Exception {
        MockHttpServletRequest request = perform("/things", Roles.PATIENT).getRequest();

        assertThat(request.getSession(false)).isNull();
    }

    private int statusOf(String path, String role) throws Exception {
        return perform(path, role).getResponse().getStatus();
    }

    private MvcResult perform(String path, String role) throws Exception {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.get(path);
        if (role != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + role);
        }
        return mockMvc.perform(request).andReturn();
    }
}
