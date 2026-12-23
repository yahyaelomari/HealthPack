package com.yahyaelomari.healthpack.common.grpc;

import com.yahyaelomari.healthpack.common.security.KeycloakRealmRoleConverter;
import com.yahyaelomari.healthpack.common.security.Roles;
import io.grpc.BindableService;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.grpc.server.GlobalServerInterceptor;
import org.springframework.grpc.server.security.AuthenticationProcessInterceptor;
import org.springframework.grpc.server.security.GrpcSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

/**
 * Every gRPC server accepts only another HealthPack service. A user's token is refused, a valid one
 * included: users go through the REST APIs, where the role and ownership rules are.
 *
 * <p>Runs before Spring Boot's own gRPC resource server, which would accept any valid token.
 */
@AutoConfiguration(
        beforeName =
                "org.springframework.boot.grpc.server.autoconfigure.security.GrpcServerOAuth2ResourceServerAutoConfiguration",
        afterName = "org.springframework.boot.grpc.server.autoconfigure.security.GrpcServerSecurityAutoConfiguration")
@ConditionalOnClass({GrpcSecurity.class, BindableService.class, JwtAuthenticationConverter.class})
@ConditionalOnBean(GrpcSecurity.class)
public class ServiceTokenServerAutoConfiguration {

    @Bean
    @GlobalServerInterceptor
    AuthenticationProcessInterceptor serviceTokenAuthentication(GrpcSecurity grpc) throws Exception {
        JwtAuthenticationConverter roles = new JwtAuthenticationConverter();
        roles.setJwtGrantedAuthoritiesConverter(new KeycloakRealmRoleConverter());
        return grpc.authorizeRequests(
                        // The health probe carries no token and gives nothing away
                        requests -> requests.methods("grpc.health.v1.Health/*")
                                .permitAll()
                                .allRequests()
                                .hasAuthority("ROLE_" + Roles.SERVICE))
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(roles)))
                .build();
    }
}
