package com.yahyaelomari.healthpack.bff.api;

import com.yahyaelomari.healthpack.bff.access.Login;
import com.yahyaelomari.healthpack.bff.access.Part;
import com.yahyaelomari.healthpack.bff.access.Viewer;
import com.yahyaelomari.healthpack.bff.access.ViewerLookup;
import com.yahyaelomari.healthpack.bff.exception.NotForYouException;
import com.yahyaelomari.healthpack.bff.exception.PatientNotFoundException;
import com.yahyaelomari.healthpack.bff.grpc.PatientClient;
import com.yahyaelomari.healthpack.bff.live.RecordChanges;
import com.yahyaelomari.healthpack.bff.live.RecordPart;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.SubscriptionMapping;
import org.springframework.stereotype.Controller;
import reactor.core.publisher.Flux;

/** Lets a page listen to changes in the record it shows. Who may listen is decided before anything is opened. */
@Controller
@RequiredArgsConstructor
public class RecordSubscriptions {

    /**
     * Only the schema has this value of its RecordPart. In the code it is no part, so nobody can take it for something
     * that a fact changes or a role may see.
     */
    private static final String LISTENING = "LISTENING";

    private final ViewerLookup viewers;
    private final PatientClient patients;
    private final RecordChanges changes;

    /**
     * For whoever sees the clinical part of the record: any practitioner, and the patient. It starts with LISTENING,
     * because a page can't tell from an open connection whether it was accepted.
     */
    @SubscriptionMapping
    public Flux<String> recordChanged(@Argument String patientId) {
        UUID id = PatientQueries.idFrom(patientId);
        Viewer viewer = viewers.current();
        if (!viewer.mayOpen(id)) {
            throw new PatientNotFoundException();
        }
        Set<Part> visible = viewer.partsOf(id);
        if (!visible.contains(Part.TIMELINE)) {
            throw new NotForYouException("live changes");
        }
        if (patients.find(List.of(id)).isEmpty()) {
            throw new PatientNotFoundException();
        }
        return changes.of(id, RecordPart.among(visible), Login.current())
                .map(RecordPart::name)
                .startWith(LISTENING);
    }
}
