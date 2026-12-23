package com.yahyaelomari.healthpack.chat.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** A REST request with the token of an invented person. */
public final class AsCaller {

    private AsCaller() {}

    public static MockHttpServletRequestBuilder as(Caller caller, MockHttpServletRequestBuilder request) {
        List<GrantedAuthority> roles = new ArrayList<>();
        if (caller.patientId() != null) {
            roles.add(new SimpleGrantedAuthority("ROLE_PATIENT"));
        }
        if (caller.practitionerId() != null) {
            roles.add(new SimpleGrantedAuthority("ROLE_PRACTITIONER"));
        }
        return request.with(jwt().jwt(token -> token.subject(caller.login())).authorities(roles));
    }

    public static MockHttpServletRequestBuilder as(Caller caller, MockHttpServletRequestBuilder request, String body) {
        return as(caller, request).contentType("application/json").content(body);
    }
}
