package com.yahyaelomari.healthpack.identity.service;

import com.yahyaelomari.healthpack.identity.api.dto.LinkUserRequest;
import com.yahyaelomari.healthpack.identity.api.dto.UserLinkResponse;
import com.yahyaelomari.healthpack.identity.domain.LinkType;
import com.yahyaelomari.healthpack.identity.domain.UserLink;
import com.yahyaelomari.healthpack.identity.exception.AlreadyLinkedException;
import com.yahyaelomari.healthpack.identity.exception.PatientNotFoundException;
import com.yahyaelomari.healthpack.identity.exception.UserLinkNotFoundException;
import com.yahyaelomari.healthpack.identity.grpc.PatientClient;
import com.yahyaelomari.healthpack.identity.mapper.UserLinkMapper;
import com.yahyaelomari.healthpack.identity.repository.UserLinkRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
@RequiredArgsConstructor
public class UserLinkService {

    private final UserLinkRepository userLinkRepository;
    private final UserLinkMapper userLinkMapper;
    private final PatientClient patientClient;

    // No transaction here: the gRPC patient check must not hold a database connection. The save runs in its own.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public UserLinkResponse link(LinkUserRequest request) {
        // A practitioner is not checked: scheduling-service offers no gRPC lookup, and a wrong ID opens nothing.
        if (request.type() == LinkType.PATIENT && !patientClient.exists(request.targetId())) {
            throw new PatientNotFoundException(request.targetId());
        }

        UserLink link = UserLink.builder()
                .subject(request.subject())
                .type(request.type())
                .targetId(request.targetId())
                .build();
        try {
            // The unique constraints decide, not a lookup first: two admins linking at once can't both win.
            return userLinkMapper.toResponse(userLinkRepository.saveAndFlush(link));
        } catch (DataIntegrityViolationException e) {
            throw new AlreadyLinkedException(e);
        }
    }

    public void unlink(UUID id) {
        UserLink link = userLinkRepository.findById(id).orElseThrow(() -> new UserLinkNotFoundException(id));
        userLinkRepository.delete(link);
    }

    /** The login of a patient or a practitioner. Nothing when the record has none. */
    @Transactional(readOnly = true)
    public Optional<UserLinkResponse> findLinkOf(LinkType type, UUID targetId) {
        return userLinkRepository.findByTypeAndTargetId(type, targetId).map(userLinkMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public LinkedIds resolve(String subject) {
        List<UserLink> links = userLinkRepository.findBySubject(subject);
        return new LinkedIds(targetOf(links, LinkType.PATIENT), targetOf(links, LinkType.PRACTITIONER));
    }

    private static UUID targetOf(List<UserLink> links, LinkType type) {
        return links.stream()
                .filter(link -> link.getType() == type)
                .map(UserLink::getTargetId)
                .findFirst()
                .orElse(null);
    }
}
