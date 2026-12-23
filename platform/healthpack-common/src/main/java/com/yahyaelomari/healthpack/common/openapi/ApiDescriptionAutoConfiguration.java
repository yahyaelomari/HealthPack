package com.yahyaelomari.healthpack.common.openapi;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

/**
 * Makes the API description say what is true of every answer: all its fields are there. A field that can be
 * null is marked {@code jakarta.annotation.Nullable} in its record. Without this, a client generated from the
 * description has to expect every single field to be missing.
 */
@AutoConfiguration
@ConditionalOnClass(OpenApiCustomizer.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@SuppressWarnings("rawtypes") // the library's own signatures use the raw Schema
public class ApiDescriptionAutoConfiguration {

    @Bean
    static OpenApiCustomizer answersHaveAllTheirFields() {
        return ApiDescriptionAutoConfiguration::requireFieldsOfAnswers;
    }

    private static void requireFieldsOfAnswers(OpenAPI api) {
        if (api.getComponents() == null || api.getComponents().getSchemas() == null) {
            return;
        }
        Map<String, Schema> schemas = api.getComponents().getSchemas();
        // What clients send keeps its own rules: a field there may well be left out
        Set<String> sentByClients = new HashSet<>();
        bodiesOf(api).forEach(body -> collect(body.getSchema(), schemas, sentByClients));
        schemas.forEach((name, schema) -> {
            if (!sentByClients.contains(name) && schema.getProperties() != null) {
                requireAll(schema);
            }
        });
    }

    private static Stream<MediaType> bodiesOf(OpenAPI api) {
        return api.getPaths().values().stream()
                .flatMap(path -> path.readOperations().stream())
                .map(Operation::getRequestBody)
                .filter(body -> body != null && body.getContent() != null)
                .flatMap(body -> body.getContent().values().stream());
    }

    /** Adds the names of a schema and of everything inside it. */
    private static void collect(Schema schema, Map<String, Schema> schemas, Set<String> names) {
        if (schema == null) {
            return;
        }
        if (schema.get$ref() != null) {
            String name = schema.get$ref().substring(schema.get$ref().lastIndexOf('/') + 1);
            if (names.add(name)) {
                collect(schemas.get(name), schemas, names);
            }
        }
        partsOf(schema).forEach(part -> collect(part, schemas, names));
    }

    private static List<Schema> partsOf(Schema<?> schema) {
        List<Schema> parts = new ArrayList<>();
        if (schema.getProperties() != null) {
            parts.addAll(schema.getProperties().values());
        }
        if (schema.getItems() != null) {
            parts.add(schema.getItems());
        }
        Stream.of(schema.getAllOf(), schema.getAnyOf(), schema.getOneOf())
                .filter(choices -> choices != null)
                .forEach(parts::addAll);
        return parts;
    }

    private static void requireAll(Schema<?> schema) {
        schema.setRequired(List.copyOf(schema.getProperties().keySet()));
    }
}
