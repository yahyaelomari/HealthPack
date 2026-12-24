package com.yahyaelomari.healthpack.chat.api;

import static com.yahyaelomari.healthpack.chat.support.AsCaller.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.live.Presence;
import com.yahyaelomari.healthpack.chat.repository.ChatRoomRepository;
import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.chat.support.OtherServices;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Opening, listing and closing rooms, from the request to the database. The other services are stand-ins over gRPC. */
@SpringBootTest
@AutoConfigureMockMvc
class RoomApiTest extends AbstractIntegrationTest {

    private static final String ROOMS = "/api/v1/chat/rooms";
    private static final String WITH_ASSISTANT = "{\"assistant\": true}";

    private final Caller patient = OtherServices.patient();
    private final Caller practitioner = OtherServices.practitioner();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ChatRoomRepository rooms;

    @Autowired
    private Presence presence;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void theyHaveAnAppointment() {
        OtherServices.meet(patient, practitioner);
    }

    @AfterEach
    void everythingRunsAgain() {
        OtherServices.startAll();
    }

    @Test
    void twoPeopleHaveOneRoomWhoeverOpensIt() throws Exception {
        String id = idOf(open(patient, with(practitioner))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("CARE"))
                .andExpect(jsonPath("$.patientId").value(patient.patientId().toString()))
                .andExpect(jsonPath("$.practitionerId")
                        .value(practitioner.practitionerId().toString()))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.unread").value(0))
                .andExpect(jsonPath("$.online").value(false))
                .andExpect(jsonPath("$.answering").value(false)));

        open(patient, with(practitioner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
        open(practitioner, with(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
    }

    @Test
    void aPatientHasOneRoomWithTheAssistant() throws Exception {
        String id = idOf(open(patient, WITH_ASSISTANT)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("ASSISTANT"))
                .andExpect(jsonPath("$.practitionerId").value(nullValue()))
                .andExpect(jsonPath("$.online").value(nullValue())));

        open(patient, WITH_ASSISTANT)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
        open(practitioner, WITH_ASSISTANT).andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void openedByBothAtTheSameMomentItIsStillOneRoom(boolean withAssistant) throws Exception {
        Callable<Integer> one = () -> statusOf(patient, withAssistant ? WITH_ASSISTANT : with(practitioner));
        Callable<Integer> other = withAssistant ? one : () -> statusOf(practitioner, with(patient));

        List<Integer> answers = atTheSameMoment(one, other);

        assertThat(answers).containsExactlyInAnyOrder(201, 200);
        assertThat(roomsOf(patient)).isOne();
        assertThat(factsOf(patient)).containsExactly("chat-room.opened");
    }

    @Test
    void aPatientWritesOnlyToSomebodyWhoTreatsThem() throws Exception {
        Caller stranger = OtherServices.practitioner();

        open(patient, with(stranger))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("appointment")));

        assertThat(roomsOf(patient)).isZero();
    }

    @Test
    void aPractitionerWritesOnlyToAPatientOfTheClinic() throws Exception {
        Caller nobody = new Caller("nobody", UUID.randomUUID(), null);
        open(practitioner, with(nobody)).andExpect(status().isNotFound());

        OtherServices.left(patient);
        open(practitioner, with(patient)).andExpect(status().isConflict());

        assertThat(roomsOf(patient)).isZero();
    }

    @ParameterizedTest
    @CsvSource({"identity, true", "scheduling, true", "identity, false", "patient, false"})
    void nothingIsOpenedWhileNobodyCanTellWhoTheyAre(String down, boolean byPatient) throws Exception {
        OtherServices.stop(down);

        (byPatient ? open(patient, with(practitioner)) : open(practitioner, with(patient)))
                .andExpect(status().isServiceUnavailable());

        assertThat(roomsOf(patient)).isZero();
    }

    @Test
    void aRoomThatExistsOpensAlsoWhileTheOtherServicesAreDown() throws Exception {
        open(patient, with(practitioner)).andExpect(status().isCreated());
        OtherServices.stop("scheduling");
        OtherServices.stop("patient");

        open(patient, with(practitioner)).andExpect(status().isOk());
        open(practitioner, with(patient)).andExpect(status().isOk());
    }

    @Test
    void nobodyOpensARoomForSomebodyElse() throws Exception {
        open(patient, with(patient)).andExpect(status().isForbidden());
        open(practitioner, with(practitioner)).andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"assistant\": false}",
                "{\"assistant\": true, \"practitionerId\": \"11111111-1111-4111-8111-111111111111\"}",
                "{\"patientId\": \"11111111-1111-4111-8111-111111111111\","
                        + " \"practitionerId\": \"11111111-1111-4111-8111-111111111111\"}",
                "{\"practitionerId\": \"somebody\"}"
            })
    void anUnclearRequestIsRefused(String body) throws Exception {
        open(patient, body).andExpect(status().isBadRequest());
    }

    @Test
    void aLoginWithoutARecordHasNoRooms() throws Exception {
        open(patient, with(practitioner)).andExpect(status().isCreated());
        OtherServices.unlink(patient);

        list(patient).andExpect(status().isOk()).andExpect(jsonPath("$.content").isEmpty());
        open(patient, with(practitioner))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(containsString("linked")));
    }

    @Test
    void theRoomWithTheLastMessageComesFirst() throws Exception {
        Caller second = OtherServices.practitioner();
        OtherServices.meet(patient, second);
        String quiet = idOf(open(patient, with(practitioner)));
        String busy = idOf(open(patient, with(second)));
        write(practitioner, quiet);
        write(practitioner, quiet);

        list(patient)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains(quiet, busy)))
                .andExpect(jsonPath("$.content[*].unread").value(contains(2, 0)))
                .andExpect(jsonPath("$.page.totalElements").value(2));
        // What somebody wrote themselves isn't news to them
        list(practitioner)
                .andExpect(jsonPath("$.content[*].id").value(contains(quiet)))
                .andExpect(jsonPath("$.content[0].unread").value(0));
    }

    /** The room of an assistant has no practitioner, and somebody's missing patient record must not match that. */
    @Test
    void nobodySeesTheRoomsOfOthers() throws Exception {
        open(patient, WITH_ASSISTANT).andExpect(status().isCreated());
        open(patient, with(practitioner)).andExpect(status().isCreated());

        list(OtherServices.patient()).andExpect(jsonPath("$.content").isEmpty());
        list(OtherServices.practitioner()).andExpect(jsonPath("$.content").isEmpty());
        list(practitioner).andExpect(jsonPath("$.content[*].type").value(contains("CARE")));
    }

    @Test
    void aPractitionerWhoIsAlsoAPatientHasBothKindsOfRooms() throws Exception {
        Caller both = OtherServices.link(UUID.randomUUID(), UUID.randomUUID());
        OtherServices.meet(both, practitioner);
        String asPatient = idOf(open(both, with(practitioner)).andExpect(status().isCreated()));
        String asPractitioner = idOf(open(both, "{\"patientId\": \"%s\"}".formatted(patient.patientId()))
                .andExpect(status().isCreated()));

        list(both).andExpect(jsonPath("$.content[*].id").value(contains(asPractitioner, asPatient)));
    }

    /** Somebody who lost the role keeps the link for a while. */
    @Test
    void aRecordCountsOnlyWithTheRoleForIt() throws Exception {
        Caller formerPractitioner = OtherServices.link(UUID.randomUUID(), UUID.randomUUID());
        OtherServices.meet(patient, formerPractitioner);
        open(patient, with(new Caller("same", null, formerPractitioner.practitionerId())))
                .andExpect(status().isCreated());
        Caller asPatient = new Caller(formerPractitioner.login(), formerPractitioner.patientId(), null);

        list(asPatient).andExpect(jsonPath("$.content").isEmpty());
        open(asPatient, with(patient)).andExpect(status().isForbidden());
    }

    @Test
    void theListSaysWhoIsConnected() throws Exception {
        open(patient, with(practitioner));
        presence.seen(practitioner.practitionerId(), "a tab");

        list(patient).andExpect(jsonPath("$.content[0].online").value(true));
        list(practitioner).andExpect(jsonPath("$.content[0].online").value(false));
    }

    @ParameterizedTest
    @CsvSource({"-1, 20", "0, 0", "0, 101", "1000001, 20", "x, 20"})
    void anImpossiblePageIsRefused(String page, String size) throws Exception {
        mockMvc.perform(as(patient, get(ROOMS)).param("page", page).param("size", size))
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlyThePractitionerOfARoomClosesIt() throws Exception {
        String id = idOf(open(patient, with(practitioner)));

        close(patient, id).andExpect(status().isForbidden());
        close(OtherServices.practitioner(), id).andExpect(status().isNotFound());
        close(practitioner, UUID.randomUUID().toString()).andExpect(status().isNotFound());

        close(practitioner, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        close(practitioner, id).andExpect(status().isConflict());
        assertThat(factsOf(patient)).containsExactly("chat-room.opened", "chat-room.closed");
    }

    @Test
    void onlyThePractitionerOpensAClosedRoomAgain() throws Exception {
        String id = idOf(open(patient, with(practitioner)));
        close(practitioner, id);

        open(patient, with(practitioner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        open(practitioner, with(patient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.status").value("OPEN"));

        assertThat(factsOf(patient)).containsExactly("chat-room.opened", "chat-room.closed", "chat-room.opened");
    }

    private static List<Integer> atTheSameMoment(Callable<Integer> one, Callable<Integer> other) throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        try (ExecutorService both = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = both.submit(() -> {
                start.await();
                return one.call();
            });
            Future<Integer> second = both.submit(() -> {
                start.await();
                return other.call();
            });
            return List.of(first.get(), second.get());
        }
    }

    private int statusOf(Caller caller, String body) throws Exception {
        return open(caller, body).andReturn().getResponse().getStatus();
    }

    private long roomsOf(Caller owner) {
        return rooms.findAll().stream()
                .filter(room -> room.getPatientId().equals(owner.patientId()))
                .count();
    }

    private List<String> factsOf(Caller owner) {
        return jdbc.sql("""
                        SELECT event ->> 'type' FROM outbox_event
                        WHERE event -> 'data' ->> 'patientId' = :patient ORDER BY position""")
                .param("patient", owner.patientId().toString())
                .query(String.class)
                .list();
    }

    private ResultActions open(Caller caller, String body) throws Exception {
        return mockMvc.perform(as(caller, post(ROOMS), body));
    }

    private ResultActions list(Caller caller) throws Exception {
        return mockMvc.perform(as(caller, get(ROOMS)));
    }

    private ResultActions close(Caller caller, String id) throws Exception {
        return mockMvc.perform(as(caller, post(ROOMS + "/{id}/close", id)));
    }

    private void write(Caller caller, String id) throws Exception {
        mockMvc.perform(as(caller, post(ROOMS + "/{id}/messages", id), """
                        {"body": "Hello", "clientId": "%s"}""".formatted(UUID.randomUUID())))
                .andExpect(status().isCreated());
    }

    private static String with(Caller other) {
        return other.patientId() != null
                ? "{\"patientId\": \"" + other.patientId() + "\"}"
                : "{\"practitionerId\": \"" + other.practitionerId() + "\"}";
    }

    private static String idOf(ResultActions opened) throws Exception {
        return JsonPath.read(opened.andReturn().getResponse().getContentAsString(), "$.id");
    }
}
