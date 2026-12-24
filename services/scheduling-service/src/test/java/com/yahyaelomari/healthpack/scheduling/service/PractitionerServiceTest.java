package com.yahyaelomari.healthpack.scheduling.service;

import com.yahyaelomari.healthpack.scheduling.api.dto.RegisterPractitionerRequest;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.domain.Specialty;
import com.yahyaelomari.healthpack.scheduling.event.PractitionerFacts;
import com.yahyaelomari.healthpack.scheduling.exception.DuplicateNpiException;
import com.yahyaelomari.healthpack.scheduling.exception.PractitionerNotFoundException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.yahyaelomari.healthpack.scheduling.mapper.PractitionerMapper;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PractitionerServiceTest {

    @Mock
    private PractitionerRepository practitionerRepository;

    @Mock
    private PractitionerMapper practitionerMapper;

    @Mock
    private PractitionerFacts facts;

    @InjectMocks
    private PractitionerService practitionerService;

    @Test
    void registerSavesAPractitionerWithTheGivenNpi() {
        when(practitionerRepository.saveAndFlush(any(Practitioner.class))).thenAnswer(call -> call.getArgument(0));

        practitionerService.register(
                new RegisterPractitionerRequest("1234567890", "Dr. Jamie Doe", Specialty.CARDIOLOGY));

        verify(practitionerRepository).saveAndFlush(argThat(p -> p.getNpi().equals("1234567890")));
    }

    @Test
    void findByIdThrowsWhenThePractitionerDoesNotExist() {
        UUID id = UUID.randomUUID();
        when(practitionerRepository.findById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> practitionerService.findById(id))
                .isInstanceOf(PractitionerNotFoundException.class);
    }

    @Test
    void registerThrowsDuplicateNpiWhenTheNpiConstraintIsViolated() {
        when(practitionerRepository.saveAndFlush(any(Practitioner.class)))
                .thenThrow(new DataIntegrityViolationException("x", new RuntimeException("violates unique constraint \"uk_practitioner_npi\"")));

        assertThatThrownBy(() -> practitionerService.register(
                new RegisterPractitionerRequest("1234567890", "Dr. Jamie Doe", Specialty.CARDIOLOGY)))
                .isInstanceOf(DuplicateNpiException.class);
    }

    @Test
    void registerRethrowsOtherIntegrityViolations() {
        when(practitionerRepository.saveAndFlush(any(Practitioner.class)))
                .thenThrow(new DataIntegrityViolationException("x", new RuntimeException("violates not-null constraint")));

        assertThatThrownBy(() -> practitionerService.register(
                new RegisterPractitionerRequest("1234567890", "Dr. Jamie Doe", Specialty.CARDIOLOGY)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aSearchWithoutASpecialtyFindsEveryone() {
        when(practitionerRepository.findAll(any(Pageable.class))).thenReturn(Page.empty());

        practitionerService.search(null, Pageable.ofSize(20));

        verify(practitionerRepository, never()).findBySpecialty(any(), any());
    }
}
