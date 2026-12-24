package com.yahyaelomari.healthpack.bff.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import graphql.ErrorClassification;
import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import graphql.schema.DataFetchingEnvironment;
import lombok.extern.slf4j.Slf4j;
import org.springframework.graphql.execution.DataFetcherExceptionResolverAdapter;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;

/**
 * What the caller reads when a field couldn't be loaded: what the exception wants to tell them, or nothing but "our
 * side". Never the text of an exception that wasn't written for them.
 */
@Slf4j
@Component
public class FieldErrors extends DataFetcherExceptionResolverAdapter {

    private static final ErrorClassification UNAVAILABLE = ErrorClassification.errorClassification("UNAVAILABLE");

    public FieldErrors() {
        setThreadLocalContextAware(true); // so that the log line below has the correlation ID
    }

    @Override
    protected GraphQLError resolveToSingleError(Throwable failure, DataFetchingEnvironment field) {
        if (!(failure instanceof ProblemException)) {
            log.error("The field {} failed", field.getExecutionStepInfo().getPath(), failure);
        }
        return describe(failure, GraphqlErrorBuilder.newError(field));
    }

    /** @param error with the place in the query, if there is one */
    static GraphQLError describe(Throwable failure, GraphqlErrorBuilder<?> error) {
        if (failure instanceof ProblemException problem) {
            return error.errorType(kindOf(problem.getStatusCode()))
                    .message(problem.getMessage())
                    .build();
        }
        return error.errorType(ErrorType.INTERNAL_ERROR)
                .message("Something went wrong on our side")
                .build();
    }

    private static ErrorClassification kindOf(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> ErrorType.BAD_REQUEST;
            case 403 -> ErrorType.FORBIDDEN;
            case 404 -> ErrorType.NOT_FOUND;
            case 503 -> UNAVAILABLE;
            default -> ErrorType.INTERNAL_ERROR;
        };
    }
}
