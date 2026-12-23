package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.api.dto.PreferenceResponse;
import com.yahyaelomari.healthpack.notification.api.dto.SetPreferenceRequest;
import com.yahyaelomari.healthpack.notification.config.NotificationProperties;
import com.yahyaelomari.healthpack.notification.domain.NotificationPreference;
import com.yahyaelomari.healthpack.notification.repository.NotificationPreferenceRepository;
import java.time.ZoneId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
@RequiredArgsConstructor
public class PreferenceService {

    private final NotificationPreferenceRepository preferences;
    private final NotificationProperties defaults;

    /** Someone who never changed anything has the defaults, so this is never "not found". */
    @Transactional(readOnly = true)
    public NotificationPreference of(UUID recipientId) {
        return preferences.findById(recipientId).orElseGet(() -> standard(recipientId));
    }

    @Transactional(readOnly = true)
    public PreferenceResponse find(UUID recipientId) {
        return PreferenceResponse.of(of(recipientId));
    }

    public PreferenceResponse set(UUID recipientId, SetPreferenceRequest request) {
        NotificationPreference preference = of(recipientId);
        preference.change(
                request.emailEnabled(),
                request.smsEnabled(),
                request.quietStart(),
                request.quietEnd(),
                ZoneId.of(request.timeZone()));
        return PreferenceResponse.of(preferences.save(preference));
    }

    private NotificationPreference standard(UUID recipientId) {
        return new NotificationPreference(
                recipientId, true, false, defaults.quietStart(), defaults.quietEnd(), defaults.timeZone());
    }
}
