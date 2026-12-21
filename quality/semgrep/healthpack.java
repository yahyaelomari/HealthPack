// Fixtures for healthpack.yml: "ruleid" lines must match, "ok" lines must not. Never compiled.
class Fixtures {
    KafkaTemplate<String, Object> kafka;
    PatientLookupServiceBlockingStub stub;

    @Transactional
    void badSend() {
        // ruleid: messaging-send-inside-transaction
        kafka.send("encounters", "x");
    }

    void relaySend() {
        // ok: messaging-send-inside-transaction
        kafka.send("encounters", "x");
    }

    void calls() {
        // ruleid: grpc-call-without-deadline
        stub.getPatient(request);
        // ok: grpc-call-without-deadline
        stub.withDeadlineAfter(2, TimeUnit.SECONDS).getPatient(request);
    }

    void logs(Patient patient) {
        // ruleid: patient-data-in-log
        log.info("opened for {}", patient.getLastName());
        // ok: patient-data-in-log
        log.info("opened for {}", patient.getId());
    }

    // ruleid: no-disabled-test
    @Disabled("flaky")
    @Test
    void skipped() {}

    // ok: no-disabled-test
    @Test
    void runs() {}
}

@Service
@Transactional
class ClassLevel {
    KafkaTemplate<String, Object> kafka;

    void bad() {
        // ruleid: messaging-send-inside-transaction
        kafka.send("encounters", "x");
    }
}

// ruleid: no-container-per-test-class
@Testcontainers
class PerClassContainer {}

// ok: no-container-per-test-class
class SharedContainer extends AbstractIntegrationTest {}
