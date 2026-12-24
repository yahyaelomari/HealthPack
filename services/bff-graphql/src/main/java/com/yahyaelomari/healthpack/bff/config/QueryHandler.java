package com.yahyaelomari.healthpack.bff.config;

import graphql.GraphqlErrorBuilder;
import java.util.List;
import org.reactivestreams.Publisher;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.graphql.server.WebGraphQlHandler;
import org.springframework.graphql.server.WebGraphQlResponse;
import org.springframework.graphql.server.webmvc.GraphQlHttpHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;
import reactor.core.publisher.Mono;

/**
 * Answers queries. Somebody who asks for a subscription in the same way gets an error that says what is missing. Without
 * this, Spring tries to write the stream itself as JSON.
 */
@Component
class QueryHandler extends GraphQlHttpHandler {

    QueryHandler(WebGraphQlHandler graphQl) {
        super(graphQl);
    }

    @Override
    protected ServerResponse prepareResponse(ServerRequest request, Mono<WebGraphQlResponse> answer) {
        return super.prepareResponse(request, answer.map(QueryHandler::withoutStream));
    }

    // Nobody has subscribed to it yet, so there is nothing to let go of
    private static WebGraphQlResponse withoutStream(WebGraphQlResponse response) {
        if (!(response.getData() instanceof Publisher<?>)) {
            return response;
        }
        return response.transform(changed -> changed.data(null)
                .errors(List.of(GraphqlErrorBuilder.newError()
                        .errorType(ErrorType.BAD_REQUEST)
                        .message("A subscription needs the header Accept: text/event-stream")
                        .build())));
    }
}
