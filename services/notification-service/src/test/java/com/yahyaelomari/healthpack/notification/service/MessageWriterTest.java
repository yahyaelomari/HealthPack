package com.yahyaelomari.healthpack.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.notification.config.EmailProperties;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.thymeleaf.autoconfigure.ThymeleafAutoConfiguration;

/** The real wording and the real template. */
@SpringBootTest(classes = MessageWriter.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ImportAutoConfiguration({MessageSourceAutoConfiguration.class, ThymeleafAutoConfiguration.class})
@EnableConfigurationProperties(EmailProperties.class)
class MessageWriterTest {

    @Autowired
    private MessageWriter writer;

    @ParameterizedTest
    @EnumSource(NotificationTemplate.class)
    void everyMessageIsCompleteInBothForms(NotificationTemplate template) {
        Email email = writer.email(template, variables("Dr. Jamie Doe"));

        // 9:00 UTC is 10:00 at the practice
        String time = "Monday 5 January 2099 at 10:00 (Europe/Paris)";
        assertThat(email.subject()).startsWith("Your appointment").doesNotContain("Doe", "2099");
        assertThat(email.text()).contains("Dr. Jamie Doe", time, "http://localhost:3030/appointments");
        assertThat(email.html())
                .contains("Dr. Jamie Doe", time, "href=\"http://localhost:3030/appointments\"", email.subject())
                .doesNotContain(" th:", "${");
    }

    @Test
    void aNameCannotBringItsOwnHtml() {
        Email email = writer.email(NotificationTemplate.APPOINTMENT_BOOKED, variables("<img src=x>"));

        assertThat(email.html()).contains("&lt;img src=x&gt;").doesNotContain("<img");
    }

    @ParameterizedTest
    @EnumSource(NotificationTemplate.class)
    void aTextMessageIsShortAndNamesNobody(NotificationTemplate template) {
        String sms = writer.sms(template, variables("Dr. Jamie Doe"));

        // One text message holds 160 characters
        assertThat(sms)
                .startsWith("HealthPack: Your appointment")
                .contains("5 January 2099 at 10:00")
                .doesNotContain("Doe");
        assertThat(sms).hasSizeLessThanOrEqualTo(160);
    }

    private static Map<String, String> variables(String practitioner) {
        return Map.of("practitioner", practitioner, "startsAt", "2099-01-05T09:00:00Z", "timeZone", "Europe/Paris");
    }
}
