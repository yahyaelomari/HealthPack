package com.yahyaelomari.healthpack.bff.config;

import graphql.execution.AbortExecutionException;
import graphql.execution.ExecutionContext;
import graphql.introspection.Introspection;
import graphql.language.Argument;
import graphql.language.ArrayValue;
import graphql.language.Field;
import graphql.language.FragmentDefinition;
import graphql.language.FragmentSpread;
import graphql.language.InlineFragment;
import graphql.language.Selection;
import graphql.language.SelectionSet;
import graphql.language.TypeName;
import graphql.language.VariableReference;
import graphql.schema.GraphQLCompositeType;
import graphql.schema.GraphQLFieldDefinition;
import graphql.schema.GraphQLList;
import graphql.schema.GraphQLTypeUtil;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * Works out how much a query asks for, before it runs. Every field costs a point, and what is inside a list costs its
 * points for each element. A field at the top costs 1000 more, because it makes calls of its own to other services,
 * while the fields below share theirs.
 *
 * <p>graphql-java has instrumentations for this. They walk through each fragment only once, so a fragment that is used
 * fifty times costs as much as one that is used once, and a small query could ask for fifty times too much.
 */
class QuerySize {

    /** A guess for a list of which nobody knows the length yet. Appointments are at most 5, lab values can be more. */
    private static final int USUAL_LIST = 20;

    private static final int POINTS_FOR_CALLS = 1000;

    /** @param depth how many fields are inside each other */
    record Size(int depth, long points) {

        private static final Size NOTHING = new Size(0, 0);

        private Size and(Size other) {
            return new Size(Math.max(depth, other.depth), points + other.points);
        }
    }

    private final ExecutionContext query;
    private final long mostPoints;
    /** Each fragment is measured once and the result used again, or fragments inside fragments would take forever. */
    private final Map<String, Size> fragments = new HashMap<>();

    /** @param mostPoints nobody has to know how far above this a query is */
    QuerySize(ExecutionContext query, long mostPoints) {
        this.query = query;
        this.mostPoints = mostPoints;
    }

    /** @throws AbortExecutionException when these fields cost more than the most */
    Size of(SelectionSet fields, GraphQLCompositeType parent) {
        Size size = Size.NOTHING;
        for (Selection<?> selection : fields.getSelections()) {
            size = size.and(of(selection, parent));
            if (size.points > mostPoints) {
                throw new AbortExecutionException(
                        "The query asks for too much: it costs more than " + mostPoints + " points");
            }
        }
        return size;
    }

    private Size of(Selection<?> selection, GraphQLCompositeType parent) {
        return switch (selection) {
            case Field field -> ofField(field, parent);
            case InlineFragment fragment -> of(fragment.getSelectionSet(), typeOf(fragment.getTypeCondition(), parent));
            case FragmentSpread spread -> ofFragment(spread.getName(), parent);
            default -> throw new AbortExecutionException("The query has something in it that nobody can measure");
        };
    }

    private Size ofField(Field field, GraphQLCompositeType parent) {
        if (field.getSelectionSet() == null) {
            return new Size(1, 1);
        }
        GraphQLFieldDefinition definition =
                Introspection.getFieldDef(query.getGraphQLSchema(), parent, field.getName());
        Size inside =
                of(field.getSelectionSet(), (GraphQLCompositeType) GraphQLTypeUtil.unwrapAll(definition.getType()));
        int calls = parent == query.getGraphQLSchema().getQueryType() ? POINTS_FOR_CALLS : 0;
        return new Size(1 + inside.depth, 1 + calls + lengthOf(field, definition) * inside.points);
    }

    // A fragment can't contain itself: such a query is refused before it gets here
    private Size ofFragment(String name, GraphQLCompositeType parent) {
        Size known = fragments.get(name);
        if (known != null) {
            return known;
        }
        FragmentDefinition fragment = query.getFragmentsByName().get(name);
        Size size = of(fragment.getSelectionSet(), typeOf(fragment.getTypeCondition(), parent));
        fragments.put(name, size);
        return size;
    }

    private GraphQLCompositeType typeOf(TypeName condition, GraphQLCompositeType parent) {
        return condition == null
                ? parent
                : (GraphQLCompositeType) query.getGraphQLSchema().getType(condition.getName());
    }

    private int lengthOf(Field field, GraphQLFieldDefinition definition) {
        if (!(GraphQLTypeUtil.unwrapNonNull(definition.getType()) instanceof GraphQLList)) {
            return 1;
        }
        return field.getArguments().stream()
                .filter(argument -> argument.getName().equals("ids"))
                .findFirst()
                .map(this::lengthOf)
                .orElse(USUAL_LIST);
    }

    // At least 1, so that no field is ever free
    private int lengthOf(Argument ids) {
        Object value = ids.getValue() instanceof VariableReference variable
                ? query.getCoercedVariables().get(variable.getName())
                : ids.getValue();
        return switch (value) {
            case ArrayValue list -> Math.max(1, list.getValues().size());
            case Collection<?> list -> Math.max(1, list.size());
            case null, default -> 1;
        };
    }
}
