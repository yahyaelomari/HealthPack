package com.yahyaelomari.healthpack.bff.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.graphql.execution.SubscriptionExceptionResolverAdapter;
import org.springframework.stereotype.Component;

/** What the caller reads when a subscription is refused or breaks off: the same as {@link FieldErrors} for a field. */
@Slf4j
@Component
public class SubscriptionErrors extends SubscriptionExceptionResolverAdapter {

    public SubscriptionErrors() {
        setThreadLocalContextAware(true); // so that the log line below has the correlation ID
    }

    @Override
    protected GraphQLError resolveToSingleError(Throwable failure) {
        if (!(failure instanceof ProblemException)) {
            log.error("A subscription failed", failure);
        }
        return FieldErrors.describe(failure, GraphqlErrorBuilder.newError());
    }
}
