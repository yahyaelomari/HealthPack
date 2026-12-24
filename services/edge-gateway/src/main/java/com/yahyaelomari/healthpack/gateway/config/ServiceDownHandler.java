package com.yahyaelomari.healthpack.gateway.config;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.codec.HttpMessageWriter;
import org.springframework.http.codec.ServerCodecConfigurer;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.reactive.result.view.ViewResolver;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;

/**
 * Says in the shape of all our errors that a service doesn't answer: 503, or 504 when it took too long. Without this a
 * refused connection would be a 500, which claims that something is broken for good.
 */
@Component
@Order(-2) // just before Spring Boot's own, which handles everything else
public class ServiceDownHandler implements WebExceptionHandler, ServerResponse.Context {

    private final ServerCodecConfigurer codecs;

    public ServiceDownHandler(ServerCodecConfigurer codecs) {
        this.codecs = codecs;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable failure) {
        Optional<HttpStatus> status = statusFor(failure);
        if (status.isEmpty() || exchange.getResponse().isCommitted()) {
            return Mono.error(failure);
        }
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                status.get(), "A part of HealthPack does not answer right now. Please try again in a moment.");
        return ServerResponse.status(status.get())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyValue(problem)
                .flatMap(answer -> answer.writeTo(exchange, this));
    }

    private static Optional<HttpStatus> statusFor(Throwable failure) {
        if (failure instanceof IOException) {
            return Optional.of(HttpStatus.SERVICE_UNAVAILABLE); // no connection, or it broke off
        }
        if (failure instanceof ResponseStatusException answer) {
            return Optional.of(answer.getStatusCode())
                    .map(code -> HttpStatus.resolve(code.value()))
                    .filter(code -> code == HttpStatus.SERVICE_UNAVAILABLE || code == HttpStatus.GATEWAY_TIMEOUT);
        }
        return Optional.empty();
    }

    @Override
    public List<HttpMessageWriter<?>> messageWriters() {
        return codecs.getWriters();
    }

    @Override
    public List<ViewResolver> viewResolvers() {
        return List.of();
    }
}
