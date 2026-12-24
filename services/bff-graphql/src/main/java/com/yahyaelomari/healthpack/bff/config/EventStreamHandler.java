package com.yahyaelomari.healthpack.bff.config;

import com.yahyaelomari.healthpack.bff.live.LiveProperties;
import graphql.ExecutionResult;
import java.io.IOException;
import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.reactivestreams.Publisher;
import org.springframework.graphql.execution.SubscriptionPublisherException;
import org.springframework.graphql.server.WebGraphQlHandler;
import org.springframework.graphql.server.WebGraphQlResponse;
import org.springframework.graphql.server.webmvc.GraphQlSseHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;
import org.springframework.web.servlet.function.ServerResponse.SseBuilder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;

/**
 * Writes what a subscription has to say as server-sent events. The format is the one of Spring's own handler, which this
 * replaces for three reasons:
 *
 * <ul>
 *   <li>Spring sends nothing before the first event, and the gateway gives up when it hears nothing for ten seconds.
 *   <li>When a request has a mistake in it, Spring says "supports only subscriptions" and not what is wrong.
 *   <li>Spring writes on the thread that has the news, so a browser that doesn't read holds up all the others. Here every
 *       connection has a virtual thread of its own.
 * </ul>
 */
@Slf4j
@Component
class EventStreamHandler extends GraphQlSseHandler {

    private static final Map<String, Object> PULSE = Map.of("pulse", true);
    private static final Map<String, Object> END = Map.of("end", true);

    private final Duration keepAlive;
    private final Duration timeout;
    private final Scheduler timer;

    EventStreamHandler(WebGraphQlHandler graphQl, LiveProperties settings, Scheduler timer) {
        super(graphQl);
        this.timer = timer;
        this.keepAlive = settings.keepAlive();
        // Every stream ends by itself before this. The web server's own limit would be 30 seconds
        this.timeout = settings.longest().plusMinutes(1);
    }

    @Override
    protected ServerResponse prepareResponse(ServerRequest request, Mono<WebGraphQlResponse> answer) {
        return ServerResponse.sse(browser -> open(browser, answer), timeout);
    }

    private void open(SseBuilder browser, Mono<WebGraphQlResponse> answer) {
        try {
            // On the thread of the request, so that the headers are out before another thread writes
            browser.comment("").send();
        } catch (IOException _) {
            return; // gone already
        }
        Thread.ofVirtual().name("event-stream").start(() -> write(browser, answer));
    }

    private void write(SseBuilder browser, Mono<WebGraphQlResponse> answer) {
        // toStream asks for the next event only when this one is written. Closing it lets go of everything behind it
        try (Stream<Map<String, Object>> events = eventsOf(answer).toStream(1)) {
            for (Iterator<Map<String, Object>> each = events.iterator(); each.hasNext(); ) {
                Map<String, Object> event = each.next();
                if (event == PULSE) {
                    browser.comment("").send();
                } else {
                    browser.event("next").data(event);
                }
            }
            browser.event("complete").data("");
        } catch (IOException _) {
            return; // The browser is gone, and that is how most streams end
        } catch (RuntimeException e) {
            log.error("A stream of events broke off", e);
        }
        browser.complete();
    }

    private Flux<Map<String, Object>> eventsOf(Mono<WebGraphQlResponse> answer) {
        Flux<Map<String, Object>> events =
                answer.flatMapMany(EventStreamHandler::eventsIn).concatWithValues(END);
        Flux<Map<String, Object>> pulse =
                Flux.interval(keepAlive, timer).onBackpressureDrop().map(_ -> PULSE);
        return Flux.merge(1, events, pulse).takeWhile(event -> event != END);
    }

    /** One for each change, or a single one with the errors when the caller may not listen. */
    private static Flux<Map<String, Object>> eventsIn(WebGraphQlResponse response) {
        return response.getData() instanceof Publisher<?> changes
                ? Flux.from(changes)
                        .cast(ExecutionResult.class)
                        .map(ExecutionResult::toSpecification)
                        .onErrorResume(SubscriptionPublisherException.class, refused -> Flux.just(refused.toMap()))
                : Flux.just(response.toMap());
    }
}
