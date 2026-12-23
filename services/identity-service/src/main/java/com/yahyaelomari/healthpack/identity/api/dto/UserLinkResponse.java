package com.yahyaelomari.healthpack.identity.api.dto;

import com.yahyaelomari.healthpack.identity.domain.LinkType;
import java.time.Instant;
import java.util.UUID;

public record UserLinkResponse(UUID id, String subject, LinkType type, UUID targetId, Instant createdAt) {}
