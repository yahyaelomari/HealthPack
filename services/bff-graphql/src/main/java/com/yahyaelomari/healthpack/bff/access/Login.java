package com.yahyaelomari.healthpack.bff.access;

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Who sent the request, as their token says.
 *
 * @param roles as in {@code Roles} of healthpack-common, without a prefix
 */
public record Login(String subject, Set<String> roles) {

    private static final String PREFIX = "ROLE_";

    /** Spring for GraphQL brings the login to the thread that loads a field, so this works in every controller. */
    public static Login current() {
        Authentication caller = Objects.requireNonNull(
                SecurityContextHolder.getContext().getAuthentication(),
                "SecurityConfig lets nobody in without a login");
        return new Login(
                caller.getName(),
                caller.getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .filter(authority -> authority != null && authority.startsWith(PREFIX))
                        .map(authority -> authority.substring(PREFIX.length()))
                        .collect(Collectors.toUnmodifiableSet()));
    }

    public boolean has(String role) {
        return roles.contains(role);
    }
}
