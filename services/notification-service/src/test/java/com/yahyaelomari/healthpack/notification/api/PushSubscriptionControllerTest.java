package com.yahyaelomari.healthpack.notification.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.notification.api.dto.PushSubscriptionResponse;
import com.yahyaelomari.healthpack.notification.exception.PushIsOffException;
import com.yahyaelomari.healthpack.notification.service.PushSubscriptionService;
import com.yahyaelomari.healthpack.notification.support.BrowserKeys;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// Who may call this is AccessRulesTest's subject
@WebMvcTest(PushSubscriptionController.class)
@AutoConfigureMockMvc(addFilters = false)
class PushSubscriptionControllerTest {

    private static final String PATH = "/api/v1/push-subscriptions";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PushSubscriptionService subscriptions;

    @MockitoBean
    private PatientAccess patientAccess;

    /** What a browser sends. */
    static String subscriptionOf(UUID patientId) {
        BrowserKeys keys = BrowserKeys.random();
        return """
                {"patientId":"%s","endpoint":"https://fcm.googleapis.com/fcm/send/abc","expirationTime":null,
                 "keys":{"p256dh":"%s","auth":"%s"}}""".formatted(patientId, keys.p256dh(), keys.auth());
    }

    @Test
    void whatABrowserSendsIsAccepted() throws Exception {
        UUID id = UUID.randomUUID();
        when(subscriptions.subscribe(any())).thenReturn(new PushSubscriptionResponse(id));

        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(subscriptionOf(UUID.randomUUID())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()));
    }

    @ParameterizedTest
    @CsvSource({
        "p256dh\":, wrong\":",
        "auth\":, wrong\":",
        "endpoint\":, wrong\":",
        "patientId\":, wrong\":",
        "p256dh\":\"B, p256dh\":\"X",
        "auth\":\", auth\":\"tooLong",
    })
    void aMissingOrBrokenPartIsA400(String part, String replacement) throws Exception {
        String broken = subscriptionOf(UUID.randomUUID()).replace(part, replacement);

        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(broken))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(subscriptions);
    }

    @Test
    void withoutAKeyPairThereIsNothingToSubscribeTo() throws Exception {
        when(subscriptions.key()).thenThrow(new PushIsOffException());

        mockMvc.perform(get(PATH + "/key")).andExpect(status().isNotFound());
    }
}
