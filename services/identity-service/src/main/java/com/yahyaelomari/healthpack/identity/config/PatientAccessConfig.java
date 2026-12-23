package com.yahyaelomari.healthpack.identity.config;

import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.identity.service.UserLinkService;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The same check of "is this your own record?" as in the other services. They ask this service over gRPC; here the
 * links are in its own database.
 */
@Configuration
public class PatientAccessConfig {

    @Bean
    public LinkedPatientLookup linkedPatientLookup(UserLinkService userLinks) {
        return subject -> Optional.ofNullable(userLinks.resolve(subject).patientId());
    }

    @Bean
    public PatientAccess patientAccess(LinkedPatientLookup logins) {
        return new PatientAccess(logins);
    }
}
