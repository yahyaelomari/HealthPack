package com.yahyaelomari.healthpack.notification.api.dto;

import java.util.UUID;

/** The ID is what the browser needs to unsubscribe later. */
public record PushSubscriptionResponse(UUID id) {}
