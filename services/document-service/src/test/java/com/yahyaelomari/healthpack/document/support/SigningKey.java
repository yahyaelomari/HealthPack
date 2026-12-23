package com.yahyaelomari.healthpack.document.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.document.config.SigningProperties;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;

/** A new key for one test run, made by the script that the README names. */
public final class SigningKey {

    private SigningKey() {}

    public static SigningProperties createIn(Path directory) throws IOException, InterruptedException {
        Process script = new ProcessBuilder(
                        Path.of("../../scripts/signing-key.sh").toAbsolutePath().toString(),
                        directory.resolve("key.p12").toString())
                .start();
        String lines = new String(script.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(script.waitFor()).isZero();
        Map<String, String> settings =
                lines.lines().collect(Collectors.toMap(line -> line.split("=", 2)[0], line -> line.split("=", 2)[1]));
        return new SigningProperties(settings.get("PDF_SIGNING_KEYSTORE"), settings.get("PDF_SIGNING_PASSWORD"));
    }
}
