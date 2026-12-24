package com.yahyaelomari.healthpack.pharmacy.repository;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets one prescription at a time be saved for a patient, in all copies of this service. There is no row to lock: what
 * matters is a prescription that doesn't exist yet. So PostgreSQL locks a number that stands for the patient.
 */
@Repository
@RequiredArgsConstructor
public class PatientLock {

    private final JdbcClient jdbc;

    /** Waits until it is free. PostgreSQL gives it back when the transaction ends, also when this service crashes. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void hold(UUID patientId) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:patient, 0))")
                .param("patient", patientId.toString())
                .query()
                .singleRow();
    }
}
