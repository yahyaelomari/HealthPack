package com.yahyaelomari.healthpack.bff.api;

import com.yahyaelomari.healthpack.bff.access.Login;
import com.yahyaelomari.healthpack.bff.access.Viewer;
import com.yahyaelomari.healthpack.bff.access.ViewerLookup;
import com.yahyaelomari.healthpack.bff.api.dto.Me;
import com.yahyaelomari.healthpack.bff.api.dto.Patient;
import com.yahyaelomari.healthpack.bff.exception.BadRequestException;
import com.yahyaelomari.healthpack.bff.exception.PatientNotFoundException;
import com.yahyaelomari.healthpack.bff.grpc.IdentityClient;
import com.yahyaelomari.healthpack.bff.grpc.LoginRecords;
import com.yahyaelomari.healthpack.bff.grpc.PatientClient;
import com.yahyaelomari.healthpack.common.security.Roles;
import graphql.GraphQLError;
import graphql.GraphqlErrorBuilder;
import graphql.execution.DataFetcherResult;
import graphql.execution.ResultPath;
import graphql.schema.DataFetchingEnvironment;
import jakarta.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.stereotype.Controller;

/** Opens the records that a query is about. Whose they may be is decided here, before anything is asked about them. */
@Controller
@RequiredArgsConstructor
public class PatientQueries {

    private static final int MOST_PATIENTS = 50;

    private final ViewerLookup viewers;
    private final IdentityClient identity;
    private final PatientClient patients;

    @QueryMapping
    public Patient patient(@Argument String id) {
        UUID patientId = idFrom(id);
        Patient found = open(viewers.current(), List.of(patientId)).get(patientId);
        if (found == null) {
            throw new PatientNotFoundException();
        }
        return found;
    }

    @QueryMapping
    public DataFetcherResult<List<Patient>> patients(@Argument List<String> ids, DataFetchingEnvironment field) {
        if (ids.size() > MOST_PATIENTS) {
            throw new BadRequestException("Ask for at most %d patients at once".formatted(MOST_PATIENTS));
        }
        List<UUID> patientIds = ids.stream().map(PatientQueries::idFrom).toList();
        Map<UUID, Patient> found = open(viewers.current(), patientIds);
        List<Patient> answer = new ArrayList<>();
        List<GraphQLError> errors = new ArrayList<>();
        for (UUID patientId : patientIds) {
            Patient patient = found.get(patientId);
            if (patient == null) {
                errors.add(notFound(field, answer.size()));
            }
            answer.add(patient);
        }
        return DataFetcherResult.<List<Patient>>newResult()
                .data(answer)
                .errors(errors)
                .build();
    }

    // The link says whose record it is, and the role whether it still counts
    @QueryMapping
    public Me me() {
        Login login = Login.current();
        LoginRecords records = identity.recordsOf(login.subject());
        return new Me(
                login.has(Roles.PATIENT) ? records.patientId() : null,
                login.has(Roles.PRACTITIONER) ? records.practitionerId() : null);
    }

    @SchemaMapping
    @Nullable
    public Patient patient(Me me) {
        UUID own = me.patientId();
        return own == null
                ? null
                : open(new Viewer(Set.of(), own), List.of(own)).get(own);
    }

    private Map<UUID, Patient> open(Viewer viewer, Collection<UUID> ids) {
        Set<UUID> allowed = ids.stream().filter(viewer::mayOpen).collect(Collectors.toSet());
        if (allowed.isEmpty()) {
            return Map.of();
        }
        return patients.find(allowed).stream()
                .map(patient -> patient.seenBy(viewer))
                .collect(Collectors.toMap(Patient::id, Function.identity()));
    }

    private static GraphQLError notFound(DataFetchingEnvironment field, int index) {
        ResultPath place = field.getExecutionStepInfo().getPath().segment(index);
        return GraphqlErrorBuilder.newError(field)
                .path(place)
                .errorType(ErrorType.NOT_FOUND)
                .message(PatientNotFoundException.DETAIL)
                .build();
    }

    private static UUID idFrom(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException _) {
            throw new BadRequestException("The ID of a patient is a UUID");
        }
    }
}
