package com.yahyaelomari.healthpack.bff.api;

import com.yahyaelomari.healthpack.bff.api.dto.Appointment;
import com.yahyaelomari.healthpack.bff.api.dto.Me;
import com.yahyaelomari.healthpack.bff.api.dto.Practitioner;
import com.yahyaelomari.healthpack.bff.api.dto.Prescription;
import com.yahyaelomari.healthpack.bff.api.dto.TimelineEntry;
import com.yahyaelomari.healthpack.bff.grpc.AppointmentClient;
import io.micrometer.context.ContextSnapshotFactory;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import org.dataloader.DataLoader;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.graphql.execution.BatchLoaderRegistry;
import org.springframework.stereotype.Controller;
import reactor.core.publisher.Mono;

/**
 * The practitioner behind an appointment, a timeline entry, a prescription or a login. All of these share one loader, so
 * the names in a whole page cost one call.
 */
@Controller
public class PractitionerFields {

    private final ContextSnapshotFactory contexts =
            ContextSnapshotFactory.builder().build();
    private final AppointmentClient appointments;
    private final Executor executor;

    public PractitionerFields(
            BatchLoaderRegistry loaders,
            AppointmentClient appointments,
            @Qualifier(TaskExecutionAutoConfiguration.APPLICATION_TASK_EXECUTOR_BEAN_NAME) Executor executor) {
        this.appointments = appointments;
        this.executor = executor;
        loaders.forTypePair(UUID.class, Practitioner.class)
                .withOptions(options -> options.setMaxBatchSize(PatientFields.MOST_IDS))
                .registerMappedBatchLoader((ids, _) -> Mono.fromFuture(load(ids)));
    }

    @SchemaMapping
    public CompletableFuture<Practitioner> practitioner(
            Appointment appointment, DataLoader<UUID, Practitioner> practitioners) {
        return practitioners.load(appointment.practitionerId());
    }

    @SchemaMapping
    public CompletableFuture<Practitioner> practitioner(
            TimelineEntry entry, DataLoader<UUID, Practitioner> practitioners) {
        return practitioners.load(entry.practitionerId());
    }

    @SchemaMapping
    public CompletableFuture<Practitioner> practitioner(
            Prescription prescription, DataLoader<UUID, Practitioner> practitioners) {
        return practitioners.load(prescription.practitionerId());
    }

    @SchemaMapping
    public CompletableFuture<Practitioner> practitioner(Me me, DataLoader<UUID, Practitioner> practitioners) {
        UUID own = me.practitionerId();
        return own == null ? CompletableFuture.completedFuture(null) : practitioners.load(own);
    }

    /**
     * On a thread of its own, like the batches of PatientFields, or the other fields would wait for it. Spring does that
     * for controller methods only, so here the correlation ID has to be handed over by hand.
     */
    private CompletableFuture<Map<UUID, Practitioner>> load(Set<UUID> ids) {
        return CompletableFuture.supplyAsync(
                () -> appointments.practitioners(ids), contexts.captureAll().wrapExecutor(executor));
    }
}
