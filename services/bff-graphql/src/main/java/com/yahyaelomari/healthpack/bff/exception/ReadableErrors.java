package com.yahyaelomari.healthpack.bff.exception;

import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import graphql.schema.CoercingParseValueException;
import graphql.validation.ValidationError;
import graphql.validation.ValidationErrorType;
import java.util.List;
import org.springframework.graphql.server.WebGraphQlInterceptor;
import org.springframework.graphql.server.WebGraphQlRequest;
import org.springframework.graphql.server.WebGraphQlResponse;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/**
 * graphql-java describes a value of the wrong type with the names of Java classes, such as LinkedHashMap. Those tell a
 * caller nothing and an attacker something. The place in the query stays, and that is what helps to find the mistake.
 */
@Component
public class ReadableErrors implements WebGraphQlInterceptor {

    @Override
    public Mono<WebGraphQlResponse> intercept(WebGraphQlRequest request, Chain chain) {
        return chain.next(request).map(ReadableErrors::withReadableErrors);
    }

    private static WebGraphQlResponse withReadableErrors(WebGraphQlResponse response) {
        List<GraphQLError> errors = response.getExecutionResult().getErrors();
        if (errors.stream().noneMatch(ReadableErrors::showsTheInside)) {
            return response;
        }
        List<GraphQLError> readable = errors.stream()
                .map(error -> showsTheInside(error) ? reworded(error) : error)
                .toList();
        return response.transform(changed -> changed.errors(readable));
    }

    private static boolean showsTheInside(GraphQLError error) {
        return error instanceof CoercingParseValueException
                || (error instanceof ValidationError invalid
                        && (invalid.getValidationErrorType() == ValidationErrorType.WrongType
                                || invalid.getValidationErrorType() == ValidationErrorType.BadValueForDefaultArg));
    }

    private static GraphQLError reworded(GraphQLError error) {
        return GraphqlErrorBuilder.newError()
                .errorType(error.getErrorType())
                .message("A value doesn't have the type that the schema wants here")
                .locations(error.getLocations())
                .build();
    }
}
