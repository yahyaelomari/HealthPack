package com.yahyaelomari.healthpack.notification.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.notification.api.dto.PreferenceResponse;
import com.yahyaelomari.healthpack.notification.service.PreferenceService;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// Who may call this is AccessRulesTest's subject
@WebMvcTest(PreferenceController.class)
@AutoConfigureMockMvc(addFilters = false)
class PreferenceControllerTest {

    private static final UUID PATIENT = UUID.randomUUID();
    private static final String PATH = "/api/v1/notifications/preferences/{id}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PreferenceService preferenceService;

    @MockitoBean
    private PatientAccess patientAccess;

    @Test
    void preferencesAreShown() throws Exception {
        when(preferenceService.find(PATIENT))
                .thenReturn(
                        new PreferenceResponse(true, false, LocalTime.of(22, 0), LocalTime.of(7, 0), "Europe/Paris"));

        mockMvc.perform(get(PATH, PATIENT))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"emailEnabled":true,"smsEnabled":false,"quietStart":"22:00:00","quietEnd":"07:00:00","timeZone":"Europe/Paris"}"""));
    }

    @Test
    void aCompleteChangeIsAccepted() throws Exception {
        when(preferenceService.set(any(), any())).thenReturn(new PreferenceResponse(false, false, null, null, "UTC"));

        mockMvc.perform(put(PATH, PATIENT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"emailEnabled\":false,\"smsEnabled\":false,\"timeZone\":\"UTC\"}"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"timeZone\":\"UTC\",\"smsEnabled\":false}",
                "{\"timeZone\":\"UTC\",\"emailEnabled\":true}",
                "{\"emailEnabled\":true,\"smsEnabled\":false}",
                "{\"emailEnabled\":true,\"smsEnabled\":false,\"timeZone\":\"Mars/Olympus\"}",
                "{\"emailEnabled\":true,\"smsEnabled\":false,\"timeZone\":\"UTC\",\"quietStart\":\"22:00\"}",
                "{\"emailEnabled\":true,\"smsEnabled\":false,\"timeZone\":\"UTC\",\"quietStart\":\"late\",\"quietEnd\":\"07:00\"}"
            })
    void anIncompleteOrImpossibleChangeIsA400(String body) throws Exception {
        mockMvc.perform(put(PATH, PATIENT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(preferenceService);
    }
}
