package com.yahyaelomari.healthpack.common.grpc;

import io.grpc.Status;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.function.Supplier;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.endpoint.RestClientClientCredentialsTokenResponseClient;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.web.client.RestClient;

/**
 * The token this service shows when it calls another one. Keycloak issues it to the
 * healthpack-services client; it is kept until shortly before it expires, so a gRPC call normally
 * costs no extra request.
 */
class ServiceTokens implements Supplier<String> {

    static final String REGISTRATION = "healthpack";

    // Whoever is logged in doesn't matter here: the token belongs to the service, not to the user.
    private static final Authentication SERVICE = new AnonymousAuthenticationToken(
            "service", "healthpack-services", AuthorityUtils.createAuthorityList("ROLE_SERVICE"));

    private final OAuth2AuthorizedClientManager manager;

    ServiceTokens(OAuth2AuthorizedClientManager manager) {
        this.manager = manager;
    }

    static ServiceTokens fromKeycloak(
            ClientRegistrationRepository registrations, OAuth2AuthorizedClientService tokens, Duration timeout) {
        AuthorizedClientServiceOAuth2AuthorizedClientManager manager =
                new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations, tokens);
        manager.setAuthorizedClientProvider(OAuth2AuthorizedClientProviderBuilder.builder()
                .clientCredentials(credentials -> credentials.accessTokenResponseClient(tokenEndpoint(timeout)))
                .build());
        return new ServiceTokens(manager);
    }

    @Override
    public String get() {
        OAuth2AuthorizedClient client;
        try {
            client = manager.authorize(OAuth2AuthorizeRequest.withClientRegistrationId(REGISTRATION)
                    .principal(SERVICE)
                    .build());
        } catch (RuntimeException e) {
            // To the caller this is the same as the other service being down: nothing was asked, try again later.
            throw Status.UNAVAILABLE
                    .withDescription("no service token")
                    .withCause(e)
                    .asRuntimeException();
        }
        if (client == null) {
            throw Status.UNAVAILABLE.withDescription("no service token").asRuntimeException();
        }
        return client.getAccessToken().getTokenValue();
    }

    // The same client Spring builds by default, plus timeouts: the gRPC deadline doesn't cover this request.
    private static RestClientClientCredentialsTokenResponseClient tokenEndpoint(Duration timeout) {
        JdkClientHttpRequestFactory http = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        http.setReadTimeout(timeout);
        RestClientClientCredentialsTokenResponseClient client = new RestClientClientCredentialsTokenResponseClient();
        client.setRestClient(RestClient.builder()
                .requestFactory(http)
                .messageConverters(converters -> {
                    converters.clear();
                    converters.add(new FormHttpMessageConverter());
                    converters.add(new OAuth2AccessTokenResponseHttpMessageConverter());
                })
                .defaultStatusHandler(new OAuth2ErrorResponseErrorHandler())
                .build());
        return client;
    }
}
