package com.yahyaelomari.healthpack.common.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springdoc.core.customizers.OpenApiCustomizer;

class ApiDescriptionAutoConfigurationTest {

    record Address(@Nullable String street) {}

    record Line(@NotNull String item, @Nullable String note) {}

    record Order(List<Line> lines, @NotNull Address address) {}

    record Receipt(long number, @Nullable String discount, Address address) {}

    private final OpenApiCustomizer customizer = ApiDescriptionAutoConfiguration.answersHaveAllTheirFields();

    @Test
    void anAnswerHasAllItsFieldsAndSaysWhichCanBeNull() {
        Map<String, Schema> schemas = described();

        assertThat(requiredIn(schemas, "Receipt")).containsExactlyInAnyOrder("number", "discount", "address");
        assertThat(typesOf(schemas, "Receipt", "discount")).containsExactlyInAnyOrder("string", "null");
        assertThat(typesOf(schemas, "Receipt", "number")).containsExactly("integer");
    }

    @Test
    void whatClientsSendKeepsItsOwnRulesAllTheWayDown() {
        Map<String, Schema> schemas = described();

        assertThat(requiredIn(schemas, "Order")).containsExactly("address");
        assertThat(requiredIn(schemas, "Line")).containsExactly("item"); // inside a list
        assertThat(requiredIn(schemas, "Address")).isNull(); // in an answer too, but clients may leave it out
    }

    @Test
    void anApiWithoutAnyRecordsIsLeftAlone() {
        OpenAPI api = new OpenAPI().paths(new Paths());

        customizer.customise(api);

        assertThat(api.getComponents()).isNull();
    }

    private Map<String, Schema> described() {
        ModelConverters records = ModelConverters.getInstance(true);
        Components components = new Components();
        records.readAll(Order.class).forEach(components::addSchemas);
        records.readAll(Receipt.class).forEach(components::addSchemas);
        MediaType order = new MediaType().schema(new Schema<>().$ref("#/components/schemas/Order"));
        OpenAPI api = new OpenAPI()
                .components(components)
                .path(
                        "/orders",
                        new PathItem()
                                .get(new Operation())
                                .post(new Operation()
                                        .requestBody(new RequestBody()
                                                .content(new Content().addMediaType("application/json", order)))));

        customizer.customise(api);

        return api.getComponents().getSchemas();
    }

    @SuppressWarnings("unchecked") // a raw Schema gives a raw list
    private static List<String> requiredIn(Map<String, Schema> schemas, String name) {
        return schemas.get(name).getRequired();
    }

    private static Set<String> typesOf(Map<String, Schema> schemas, String name, String field) {
        Schema<?> schema = (Schema<?>) schemas.get(name).getProperties().get(field);
        return schema.getTypes();
    }
}
