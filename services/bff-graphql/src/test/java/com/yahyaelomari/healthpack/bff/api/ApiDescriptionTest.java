package com.yahyaelomari.healthpack.bff.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * The web app derives its types from the copy in web/openapi. When this fails, the schema changed: write a new copy
 * with {@code scripts/api-descriptions.sh bff-graphql}, and the web app's build shows what it breaks.
 */
class ApiDescriptionTest {

    private static final Path SCHEMA = Path.of("src/main/resources/graphql/schema.graphqls");
    private static final Path COPY = Path.of("../../web/openapi/bff.graphql");

    @Test
    void theWebAppKnowsThisSchema() throws IOException {
        String schema = Files.readString(SCHEMA);
        if (Boolean.getBoolean("healthpack.write-api-description")) {
            Files.createDirectories(COPY.getParent());
            Files.writeString(COPY, schema);
        }

        assertThat(COPY).hasContent(schema);
    }
}
