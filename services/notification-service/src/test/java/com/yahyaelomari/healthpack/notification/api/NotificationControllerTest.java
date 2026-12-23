package com.yahyaelomari.healthpack.notification.api;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.notification.api.dto.NotificationResponse;
import com.yahyaelomari.healthpack.notification.domain.NotificationStatus;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import com.yahyaelomari.healthpack.notification.service.NotificationQueryService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// Who may call this is AccessRulesTest's subject
@WebMvcTest(NotificationController.class)
@AutoConfigureMockMvc(addFilters = false)
class NotificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private NotificationQueryService notifications;

    @Test
    void whatFailedIsListedNewestFirst() throws Exception {
        PageRequest newestFirst = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        NotificationResponse failed = new NotificationResponse(
                UUID.randomUUID(),
                RecipientType.PATIENT,
                UUID.randomUUID(),
                NotificationTemplate.APPOINTMENT_REMINDER,
                Priority.ROUTINE,
                NotificationStatus.FAILED,
                Instant.EPOCH,
                Instant.EPOCH,
                null);
        when(notifications.find(NotificationStatus.FAILED, newestFirst))
                .thenReturn(new PageImpl<>(List.of(failed), newestFirst, 1));

        mockMvc.perform(get("/api/v1/notifications?status=FAILED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(failed.id().toString()))
                .andExpect(jsonPath("$.content[0].status").value("FAILED"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?status=LOST", "?size=100000", "?sort=variables,oops"})
    void aRequestThatMakesNoSenseIsA400(String query) throws Exception {
        mockMvc.perform(get("/api/v1/notifications" + query)).andExpect(status().isBadRequest());
        verifyNoInteractions(notifications);
    }
}
