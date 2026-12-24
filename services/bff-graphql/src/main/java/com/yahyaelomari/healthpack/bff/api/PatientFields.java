package com.yahyaelomari.healthpack.bff.api;

import com.yahyaelomari.healthpack.bff.access.Part;
import com.yahyaelomari.healthpack.bff.api.dto.Appointment;
import com.yahyaelomari.healthpack.bff.api.dto.LabValue;
import com.yahyaelomari.healthpack.bff.api.dto.Patient;
import com.yahyaelomari.healthpack.bff.api.dto.Prescription;
import com.yahyaelomari.healthpack.bff.api.dto.TimelineEntry;
import com.yahyaelomari.healthpack.bff.exception.NotForYouException;
import com.yahyaelomari.healthpack.bff.grpc.AppointmentClient;
import com.yahyaelomari.healthpack.bff.grpc.LabValueClient;
import com.yahyaelomari.healthpack.bff.grpc.PrescriptionClient;
import com.yahyaelomari.healthpack.bff.grpc.TimelineClient;
import jakarta.annotation.Nullable;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.graphql.data.method.annotation.BatchMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

/**
 * What belongs to a patient and comes from other services. Each field is loaded once for all patients of a query, and
 * the fields load at the same time.
 */
@Controller
@RequiredArgsConstructor
public class PatientFields {

    /** The most that the other services take in one call. */
    static final int MOST_IDS = 100;

    private final AppointmentClient appointments;
    private final TimelineClient timelines;
    private final LabValueClient labValues;
    private final PrescriptionClient prescriptions;

    @SchemaMapping
    public String mrn(Patient patient) {
        patient.require(Part.RECORD_NUMBER);
        return patient.mrn();
    }

    @SchemaMapping
    @Nullable
    public LocalDate birthDate(Patient patient) {
        patient.require(Part.LIFE_DATES);
        return patient.birthDate();
    }

    @SchemaMapping
    @Nullable
    public LocalDate deceasedOn(Patient patient) {
        patient.require(Part.LIFE_DATES);
        return patient.deceasedOn();
    }

    @BatchMapping(maxBatchSize = MOST_IDS)
    public Map<Patient, List<Appointment>> upcomingAppointments(List<Patient> patients) {
        return load(patients, Part.APPOINTMENTS, appointments::upcoming).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, found -> asSeen(found.getKey(), found.getValue())));
    }

    private static List<Appointment> asSeen(Patient patient, List<Appointment> appointments) {
        return patient.visible().contains(Part.REASON)
                ? appointments
                : appointments.stream().map(Appointment::withoutReason).toList();
    }

    @SchemaMapping
    @Nullable
    public String reason(Appointment appointment) {
        if (appointment.reasonHidden()) {
            throw new NotForYouException(Part.REASON.getLabel());
        }
        return appointment.reason();
    }

    @BatchMapping(maxBatchSize = MOST_IDS)
    public Map<Patient, List<TimelineEntry>> timeline(List<Patient> patients) {
        return load(patients, Part.TIMELINE, timelines::latest);
    }

    @BatchMapping(maxBatchSize = MOST_IDS)
    public Map<Patient, List<LabValue>> labValues(List<Patient> patients) {
        return load(patients, Part.LAB_VALUES, labValues::latest);
    }

    @BatchMapping(maxBatchSize = MOST_IDS)
    public Map<Patient, List<Prescription>> prescriptions(List<Patient> patients) {
        return load(patients, Part.PRESCRIPTIONS, prescriptions::current);
    }

    /**
     * Asks only if the caller may see this part of every patient in the query. A patient the other service left out of
     * its answer stays without a value, because an empty list would say "takes nothing".
     */
    private static <T> Map<Patient, List<T>> load(
            List<Patient> patients, Part part, Function<Collection<UUID>, Map<UUID, List<T>>> call) {
        patients.forEach(patient -> patient.require(part));
        Map<UUID, List<T>> found = call.apply(patients.stream().map(Patient::id).toList());
        return patients.stream()
                .filter(patient -> found.containsKey(patient.id()))
                .collect(Collectors.toMap(Function.identity(), patient -> found.get(patient.id())));
    }
}
