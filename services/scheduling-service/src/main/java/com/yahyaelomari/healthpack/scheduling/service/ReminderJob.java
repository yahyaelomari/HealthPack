package com.yahyaelomari.healthpack.scheduling.service;

import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.repository.AppointmentRepository;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

/** Reminds patients of the appointments that are coming up. */
@Component
@RequiredArgsConstructor
public class ReminderJob {

    private static final int BATCH = 100;

    private final AppointmentRepository appointments;
    private final PatientNotices notices;
    private final TransactionOperations transaction;
    private final Clock clinicClock;

    @Scheduled(fixedDelayString = "${healthpack.scheduling.reminder.sweep-interval}")
    @SchedulerLock(name = "appointment-reminders", lockAtMostFor = "10m")
    public void remindAll() {
        int reminded;
        do {
            reminded = transaction.execute(status -> remindSome());
        } while (reminded == BATCH);
    }

    /** One transaction: a reminder is in the outbox if, and only if, its appointment is ticked off. */
    private int remindSome() {
        List<Appointment> due = appointments.lockDueForReminder(clinicClock.instant(), Limit.of(BATCH));
        if (!due.isEmpty()) {
            due.forEach(notices::comingUp);
            appointments.clearReminders(due);
        }
        return due.size();
    }
}
