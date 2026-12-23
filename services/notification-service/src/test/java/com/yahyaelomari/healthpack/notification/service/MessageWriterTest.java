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
    @EnumSource(mode = EnumSource.Mode.MATCH_ALL, names = "APPOINTMENT_.*")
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
    @EnumSource(mode = EnumSource.Mode.MATCH_ALL, names = "APPOINTMENT_.*")
    void aTextMessageIsShortAndNamesNobody(NotificationTemplate template) {
        String sms = writer.sms(template, variables("Dr. Jamie Doe"));

        // One text message holds 160 characters
        assertThat(sms)
                .startsWith("HealthPack: Your appointment")
                .contains("5 January 2099 at 10:00")
                .doesNotContain("Doe");
        assertThat(sms).hasSizeLessThanOrEqualTo(160);
    }

    @Test
    void aDangerousValueNamesTheOrderAndNothingElse() {
        String order = "12121212-0000-4000-8000-000000000002";
        Map<String, String> variables = Map.of("labOrder", order);

        Email email = writer.email(NotificationTemplate.LAB_RESULT_CRITICAL, variables);
        String sms = writer.sms(NotificationTemplate.LAB_RESULT_CRITICAL, variables);

        assertThat(email.subject()).isEqualTo("A dangerous lab value needs you now");
        assertThat(email.text())
                .contains("lab order " + order, "http://localhost:3030/", "because you ordered the test")
                .doesNotContain("appointment", "you are a patient here", "null");
        assertThat(email.html())
                .contains(order, "href=\"http://localhost:3030/\"", "Open HealthPack")
                .doesNotContain(" th:", "${");
        assertThat(sms).isEqualTo("HealthPack: A dangerous lab value needs you now. Lab order " + order + ".");
    }

    private static Map<String, String> variables(String practitioner) {
        return Map.of("practitioner", practitioner, "startsAt", "2099-01-05T09:00:00Z", "timeZone", "Europe/Paris");
    }
}
