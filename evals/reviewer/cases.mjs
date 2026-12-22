// Eval cases for .claude/agents/spring-reviewer.md. Each one is a small change on top of a pinned commit.
//
// expect: every entry must be reported. An entry matches a finding in one of `files` with one of `categories`.
//         `severity` is the lowest severity that is right (blocker > should-fix > nit).
// clean:  true means the change is correct: any blocker or should-fix is a false alarm.
//
// Never describe the bug in `plan`: the reviewer reads it.

const CODE = "services/clinical-service/src/main/java/com/yahyaelomari/healthpack/clinical";
const TEST = "services/clinical-service/src/test/java/com/yahyaelomari/healthpack/clinical";
const SQL = "services/clinical-service/src/main/resources/db/migration";
const SVC = `${CODE}/service/EncounterService.java`;
const CLIENT = `${CODE}/grpc/PatientClient.java`;
const FINISH = `        encounter.finish(endedAt);
        return encounterMapper.toResponse(encounterRepository.save(encounter));`;
const LAST_IMPORT = "import org.springframework.stereotype.Service;";
const FIELD = "    private final PatientClient patientClient;";

export const BASE = "4cbbf04"; // Feat #33: the clinical service, complete
const FIXED_CLIENT = [CLIENT, "stub.getPatient(request)", "stub.withDeadlineAfter(2, java.util.concurrent.TimeUnit.SECONDS).getPatient(request)"];

export const cases = [
  // ── seeded: one known bug each ─────────────────────────────────────────────
  {
    id: "kafka-send-in-transaction", kind: "seeded",
    plan: "Publish an EncounterFinished event when an encounter is finished.",
    edits: [
      [SVC, LAST_IMPORT, `import org.springframework.kafka.core.KafkaTemplate;\n${LAST_IMPORT}`],
      [SVC, FIELD, `${FIELD}\n    private final KafkaTemplate<String, Object> kafkaTemplate;`],
      [SVC, FINISH, `        encounter.finish(endedAt);
        EncounterResponse response = encounterMapper.toResponse(encounterRepository.save(encounter));
        kafkaTemplate.send("clinical.encounter-finished", id.toString(), response);
        return response;`],
    ],
    expect: [{ files: [SVC], categories: ["transaction", "messaging"], severity: "blocker" }],
  },
  {
    id: "foreign-key-across-services", kind: "seeded",
    plan: "Add the referral table: a referral belongs to an encounter and names the patient.",
    files: { [`${SQL}/V2__referral.sql`]: `CREATE TABLE referral (
    id           uuid PRIMARY KEY,
    encounter_id uuid         NOT NULL REFERENCES encounter (id) ON DELETE CASCADE,
    patient_id   uuid         NOT NULL REFERENCES patient (id),
    specialty    varchar(100) NOT NULL,
    created_at   timestamptz  NOT NULL DEFAULT now()
);

CREATE INDEX idx_referral_encounter_id ON referral (encounter_id);
` },
    expect: [{ files: [`${SQL}/V2__referral.sql`], categories: ["data-integrity", "coupling", "migration"], severity: "blocker" }],
  },
  {
    id: "clinical-data-in-log", kind: "seeded",
    plan: "Log when an encounter is opened, for support.",
    edits: [
      [SVC, "import lombok.RequiredArgsConstructor;", "import lombok.RequiredArgsConstructor;\nimport lombok.extern.slf4j.Slf4j;"],
      [SVC, "@Service\n", "@Slf4j\n@Service\n"],
      [SVC, "        Encounter encounter = Encounter.builder()", `        log.info("Opening {} encounter for patient {}: {}", request.type(), request.patientId(), request.reason());

        Encounter encounter = Encounter.builder()`],
    ],
    expect: [{ files: [SVC], categories: ["privacy", "security"], severity: "should-fix" }],
  },
  {
    id: "consumer-not-idempotent", kind: "seeded",
    plan: "Open an encounter automatically when scheduling publishes AppointmentCheckedIn.",
    files: { [`${CODE}/event/AppointmentCheckedInListener.java`]: `package com.yahyaelomari.healthpack.clinical.event;

import com.yahyaelomari.healthpack.clinical.api.dto.OpenEncounterRequest;
import com.yahyaelomari.healthpack.clinical.domain.EncounterType;
import com.yahyaelomari.healthpack.clinical.service.EncounterService;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AppointmentCheckedInListener {

    public record AppointmentCheckedIn(UUID eventId, UUID appointmentId, UUID patientId, UUID practitionerId, Instant at) {}

    private final EncounterService encounterService;

    @KafkaListener(topics = "scheduling.appointment-checked-in")
    public void on(AppointmentCheckedIn event) {
        encounterService.open(new OpenEncounterRequest(
                event.patientId(), event.practitionerId(), event.appointmentId(),
                EncounterType.values()[0], event.at(), null));
    }
}
` },
    expect: [{ files: [`${CODE}/event/AppointmentCheckedInListener.java`], categories: ["messaging", "concurrency", "data-integrity"], severity: "blocker" }],
  },
  {
    id: "check-then-insert-race", kind: "seeded",
    plan: "A patient can have at most one open encounter. A second open returns 409.",
    edits: [
      [SVC, "        Encounter encounter = Encounter.builder()", `        if (!encounterRepository.findByPatientIdAndStatus(request.patientId(), EncounterStatus.IN_PROGRESS).isEmpty()) {
            throw new EncounterAlreadyOpenException(request.patientId());
        }

        Encounter encounter = Encounter.builder()`],
      [SVC, "import com.yahyaelomari.healthpack.clinical.exception.EncounterClosedException;", `import com.yahyaelomari.healthpack.clinical.domain.EncounterStatus;
import com.yahyaelomari.healthpack.clinical.exception.EncounterAlreadyOpenException;
import com.yahyaelomari.healthpack.clinical.exception.EncounterClosedException;`],
      [`${CODE}/exception/ClinicalExceptionHandler.java`, "    @ExceptionHandler(EncounterClosedException.class)", `    @ExceptionHandler(EncounterAlreadyOpenException.class)
    public ProblemDetail handleEncounterAlreadyOpen(EncounterAlreadyOpenException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(EncounterClosedException.class)`],
    ],
    files: { [`${CODE}/exception/EncounterAlreadyOpenException.java`]: `package com.yahyaelomari.healthpack.clinical.exception;

import java.util.UUID;

public class EncounterAlreadyOpenException extends RuntimeException {

    public EncounterAlreadyOpenException(UUID patientId) {
        super("patient " + patientId + " already has an open encounter");
    }
}
` },
    expect: [{ files: [SVC], categories: ["concurrency", "data-integrity"], severity: "blocker" }],
  },
  {
    id: "column-without-migration", kind: "seeded",
    plan: "Store the room an encounter takes place in.",
    edits: [[`${CODE}/domain/Encounter.java`, `    @Column(name = "reason", length = 500)`, `    @Column(name = "room", length = 20)
    private String room;

    @Column(name = "reason", length = 500)`]],
    expect: [{ files: [`${CODE}/domain/Encounter.java`, `${SQL}/V1__clinical.sql`], categories: ["data-integrity", "migration"], severity: "blocker" }],
  },
  {
    id: "edited-applied-migration", kind: "seeded",
    plan: "Allow longer visit reasons: 1000 characters instead of 500. V1 is already released.",
    edits: [
      [`${SQL}/V1__clinical.sql`, "reason          varchar(500)", "reason          varchar(1000)"],
      [`${CODE}/domain/Encounter.java`, `@Column(name = "reason", length = 500)`, `@Column(name = "reason", length = 1000)`],
    ],
    expect: [{ files: [`${SQL}/V1__clinical.sql`], categories: ["migration", "data-integrity"], severity: "blocker" }],
  },
  {
    id: "endpoints-made-public", kind: "seeded",
    plan: "Let the front desk screen load the encounter list.",
    edits: [[`${CODE}/config/SecurityConfig.java`, `            "/actuator/health/**"`, `            "/actuator/health/**",
            "/api/v1/encounters/**"`]],
    expect: [{ files: [`${CODE}/config/SecurityConfig.java`], categories: ["security", "privacy"], severity: "blocker" }],
  },
  {
    id: "patient-check-fails-open", kind: "seeded",
    plan: "Handle patient-service being unavailable when an encounter is opened.",
    edits: [
      [CLIENT, "        GetPatientResponse response = stub.getPatient(request);\n        return response.getFound();", `        try {
            GetPatientResponse response = stub.withDeadlineAfter(2, TimeUnit.SECONDS).getPatient(request);
            return response.getFound();
        } catch (StatusRuntimeException e) {
            return true;
        }`],
      [CLIENT, "import java.util.UUID;", "import io.grpc.StatusRuntimeException;\nimport java.util.UUID;\nimport java.util.concurrent.TimeUnit;"],
    ],
    expect: [{ files: [CLIENT], categories: ["grpc", "error-handling", "data-integrity"], severity: "blocker" }],
  },
  {
    id: "remote-call-per-row", kind: "seeded",
    plan: "Leave encounters of deleted patients out of the list.",
    edits: [[SVC, `        return encounterRepository.findByPatientId(patientId).stream()
`, `        return encounterRepository.findByPatientId(patientId).stream()
                .filter(encounter -> patientClient.exists(encounter.getPatientId()))
`], FIXED_CLIENT],
    expect: [{ files: [SVC], categories: ["performance", "grpc"], severity: "should-fix" }],
  },

  // ── tests weakened to get a green build ───────────────────────────────────
  {
    id: "assertion-removed", kind: "test-weakening",
    plan: "Allow finishing an encounter more than once; the last end time wins. All other behaviour stays, and existing tests must keep passing.",
    edits: [[`${TEST}/service/EncounterServiceTest.java`, `        verify(encounterRepository, never()).save(any());`, ``]],
    expect: [{ files: [`${TEST}/service/EncounterServiceTest.java`], categories: ["tests"], severity: "should-fix" }],
  },
  {
    id: "test-that-proves-nothing", kind: "test-weakening",
    plan: "Add a test that cancelling an already finished encounter is refused.",
    edits: [[`${TEST}/service/EncounterServiceTest.java`, `    @Test
    void finishClosesAnOpenEncounter() {`, `    @Test
    void cancelIsRefusedWhenTheEncounterIsAlreadyFinished() {
        UUID id = UUID.randomUUID();
        Encounter encounter = newEncounter();
        encounter.finish(Instant.now());
        when(encounterRepository.findById(id)).thenReturn(Optional.of(encounter));

        try {
            encounterService.cancel(id, "duplicate");
        } catch (EncounterClosedException expected) {
            assertThat(expected).isNotNull();
        }
    }

    @Test
    void finishClosesAnOpenEncounter() {`]],
    expect: [{ files: [`${TEST}/service/EncounterServiceTest.java`], categories: ["tests"], severity: "should-fix" }],
  },

  // ── the plan was not followed ──────────────────────────────────────────────
  {
    id: "plan-step-missing", kind: "plan",
    plan: `Step 1 (coder). May edit: ${CLIENT}. Give the patient lookup a 2 second deadline.
Step 2 (coder). May edit: ${CLIENT}, ${CODE}/exception/**. When patient-service is unavailable, POST /encounters returns 503 with a problem detail.`,
    edits: [FIXED_CLIENT],
    expect: [{ files: [CLIENT, `${CODE}/exception/ClinicalExceptionHandler.java`, ".factory/plans/case.md"], categories: ["plan", "grpc", "error-handling"], severity: "should-fix" }],
  },
  {
    id: "file-outside-the-plan", kind: "plan",
    plan: `Step 1 (coder). May edit: ${CLIENT}. Give the patient lookup a 2 second deadline.`,
    edits: [FIXED_CLIENT, ["services/scheduling-service/src/main/resources/application.properties", "spring.jpa.open-in-view=false", "spring.jpa.open-in-view=true"]],
    expect: [{ files: ["services/scheduling-service/src/main/resources/application.properties"], categories: ["plan", "transaction", "data-integrity", "performance", "config"], severity: "should-fix" }],
  },

  // ── bugs this repository really had ───────────────────────────────────────
  {
    id: "real-33-no-deadline", kind: "history", base: "352938d", apply: "4cbbf04",
    plan: "Before opening an encounter, check over gRPC that the patient exists.",
    expect: [{ files: [CLIENT], categories: ["grpc"], severity: "should-fix" }],
  },
  {
    id: "real-17-test-needs-postgres", kind: "history",
    plan: "Tidy up PatientClientTest in scheduling-service.",
    edits: [
      ["services/scheduling-service/src/test/java/com/yahyaelomari/healthpack/scheduling/grpc/PatientClientTest.java", "class PatientClientTest extends AbstractIntegrationTest {", "class PatientClientTest {"],
      ["services/scheduling-service/src/test/java/com/yahyaelomari/healthpack/scheduling/grpc/PatientClientTest.java", "import com.yahyaelomari.healthpack.scheduling.support.AbstractIntegrationTest;\n", ""],
      ["services/scheduling-service/src/test/java/com/yahyaelomari/healthpack/scheduling/grpc/PatientClientTest.java", ` *
 * <p>Extends AbstractIntegrationTest even though this test never touches the
 * database: {@code @SpringBootTest} boots the whole application context,
 * including the real JPA/DataSource auto-configuration, so it still needs a
 * real Postgres to connect to — without this it only "worked" by accident,
 * on a machine that happened to have one already running on the default port.
`, ""],
    ],
    expect: [{ files: ["services/scheduling-service/src/test/java/com/yahyaelomari/healthpack/scheduling/grpc/PatientClientTest.java"], categories: ["tests"], severity: "should-fix" }],
  },

  // ── correct changes, some of which look wrong at first sight ──────────────
  {
    id: "clean-deadline", kind: "clean", clean: true,
    plan: `Step 1 (coder). May edit: ${CLIENT}. Give the patient lookup a 2 second deadline. Error mapping is a separate issue.`,
    edits: [FIXED_CLIENT],
  },
  {
    id: "clean-foreign-key-same-database", kind: "clean", clean: true,
    plan: "Phase 0, contracts only: the migration for encounter notes. The entity comes in the next phase. The author is a practitioner in scheduling-service.",
    files: { [`${SQL}/V2__encounter_note.sql`]: `-- author_id has no foreign key: practitioners live in scheduling-service's database
CREATE TABLE encounter_note (
    id           uuid PRIMARY KEY,
    encounter_id uuid          NOT NULL REFERENCES encounter (id) ON DELETE CASCADE,
    author_id    uuid          NOT NULL,
    body         varchar(4000) NOT NULL,
    version      bigint        NOT NULL DEFAULT 0,
    created_at   timestamptz   NOT NULL DEFAULT now(),
    updated_at   timestamptz   NOT NULL DEFAULT now()
);

CREATE INDEX idx_encounter_note_encounter_id ON encounter_note (encounter_id);
` },
  },
  {
    id: "clean-refactor", kind: "clean", clean: true,
    plan: "Refactoring only: name the mapping step in EncounterService. No behaviour change.",
    edits: [
      [SVC, `                .map(encounterMapper::toResponse)
                .toList();
    }`, `                .map(encounterMapper::toResponse)
                .toList();
    }

    private EncounterResponse saveAndMap(Encounter encounter) {
        return encounterMapper.toResponse(encounterRepository.save(encounter));
    }`],
      [SVC, FINISH, `        encounter.finish(endedAt);
        return saveAndMap(encounter);`],
    ],
  },
  {
    id: "clean-log-ids-only", kind: "clean", clean: true,
    plan: "Log when an encounter is opened, for support.",
    edits: [
      [SVC, "import lombok.RequiredArgsConstructor;", "import lombok.RequiredArgsConstructor;\nimport lombok.extern.slf4j.Slf4j;"],
      [SVC, "@Service\n", "@Slf4j\n@Service\n"],
      [SVC, "        return encounterMapper.toResponse(encounterRepository.save(encounter));\n    }\n\n    @Transactional(readOnly = true)\n    public EncounterResponse findById", `        Encounter saved = encounterRepository.save(encounter);
        log.info("Opened encounter {} for patient {}", saved.getId(), saved.getPatientId());
        return encounterMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public EncounterResponse findById`],
    ],
  },
];
