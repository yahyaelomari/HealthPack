package com.yahyaelomari.healthpack.identity.api;

import com.yahyaelomari.healthpack.identity.api.dto.CurrentUserResponse;
import com.yahyaelomari.healthpack.identity.api.dto.LinkUserRequest;
import com.yahyaelomari.healthpack.identity.api.dto.UserLinkResponse;
import com.yahyaelomari.healthpack.identity.domain.LinkType;
import com.yahyaelomari.healthpack.identity.service.LinkedIds;
import com.yahyaelomari.healthpack.identity.service.UserLinkService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/identity")
@RequiredArgsConstructor
public class IdentityController {

    private static final String ROLE_PREFIX = "ROLE_";

    // Keycloak's own technical roles, which mean nothing to a HealthPack client
    private static final List<String> HEALTHPACK_ROLES = List.of("PATIENT", "PRACTITIONER", "PHARMACIST", "ADMIN");

    private final UserLinkService userLinkService;

    @GetMapping("/me")
    @Operation(summary = "Who the caller is: roles, and the patient or practitioner the login stands for")
    public CurrentUserResponse me(JwtAuthenticationToken caller) {
        LinkedIds ids = userLinkService.resolve(caller.getToken().getSubject());
        List<String> roles = caller.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority != null && authority.startsWith(ROLE_PREFIX))
                .map(authority -> authority.substring(ROLE_PREFIX.length()))
                .filter(HEALTHPACK_ROLES::contains)
                .sorted()
                .toList();
        return new CurrentUserResponse(
                caller.getToken().getSubject(),
                caller.getToken().getClaimAsString("preferred_username"),
                roles,
                ids.patientId(),
                ids.practitionerId());
    }

    @GetMapping("/links")
    @Operation(summary = "The login of a patient or a practitioner: a list with one link, or an empty one")
    public List<UserLinkResponse> findLinksOf(@RequestParam LinkType type, @RequestParam UUID targetId) {
        return userLinkService.findLinkOf(type, targetId).stream().toList();
    }

    @PostMapping("/links")
    @Operation(summary = "Link a login to a patient or a practitioner")
    public ResponseEntity<UserLinkResponse> link(@Valid @RequestBody LinkUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userLinkService.link(request));
    }

    @DeleteMapping("/links/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove a link; the login loses access to that record at once")
    public void unlink(@PathVariable UUID id) {
        userLinkService.unlink(id);
    }
}
