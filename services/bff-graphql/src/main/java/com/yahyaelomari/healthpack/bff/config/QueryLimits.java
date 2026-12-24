package com.yahyaelomari.healthpack.bff.config;

import graphql.ExecutionResult;
import graphql.execution.AbortExecutionException;
import graphql.execution.ExecutionContext;
import graphql.execution.instrumentation.InstrumentationContext;
import graphql.execution.instrumentation.InstrumentationState;
import graphql.execution.instrumentation.SimplePerformantInstrumentation;
import graphql.execution.instrumentation.parameters.InstrumentationExecuteOperationParameters;
import graphql.language.Field;
import graphql.language.OperationDefinition;
import graphql.language.SelectionSet;
import graphql.schema.GraphQLSchema;
import jakarta.annotation.Nullable;
import org.springframework.stereotype.Component;

/**
 * Refuses a query that asks for too much, before any other service hears of it. With GraphQL the caller decides how much
 * work a request is, so a short query can be a big one. {@link QuerySize} explains the points.
 */
@Component
class QueryLimits extends SimplePerformantInstrumentation {

    private final QueryLimitProperties limits;

    QueryLimits(QueryLimitProperties limits) {
        this.limits = limits;
    }

    @Override
    @Nullable
    public InstrumentationContext<ExecutionResult> beginExecuteOperation(
            InstrumentationExecuteOperationParameters parameters, InstrumentationState state) {
        ExecutionContext query = parameters.getExecutionContext();
        if (!asksOnlyForTheSchema(query.getOperationDefinition().getSelectionSet())) {
            check(query);
        }
        return super.beginExecuteOperation(parameters, state);
    }

    /**
     * Tools read the schema with one standard query that is far deeper than 8. It costs no call to another service, and
     * graphql-java has limits of its own for it.
     */
    private static boolean asksOnlyForTheSchema(SelectionSet top) {
        return top.getSelections().stream()
                .allMatch(selection ->
                        selection instanceof Field field && field.getName().startsWith("__"));
    }

    private void check(ExecutionContext query) {
        OperationDefinition operation = query.getOperationDefinition();
        GraphQLSchema schema = query.getGraphQLSchema();
        QuerySize.Size size = new QuerySize(query, limits.maxComplexity())
                .of(
                        operation.getSelectionSet(),
                        operation.getOperation() == OperationDefinition.Operation.SUBSCRIPTION
                                ? schema.getSubscriptionType()
                                : schema.getQueryType());
        if (size.depth() > limits.maxDepth()) {
            throw new AbortExecutionException(
                    "The query goes %d fields deep, and %d is the most".formatted(size.depth(), limits.maxDepth()));
        }
    }
}
