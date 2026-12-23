package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.api.dto.NotificationResponse;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationStatus;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class NotificationQueryService {

    private final NotificationRequestRepository requests;

    public Page<NotificationResponse> find(NotificationStatus status, Pageable pageable) {
        Page<NotificationRequest> found =
                status == null ? requests.findAll(pageable) : requests.findByStatus(status, pageable);
        return found.map(NotificationResponse::of);
    }
}
