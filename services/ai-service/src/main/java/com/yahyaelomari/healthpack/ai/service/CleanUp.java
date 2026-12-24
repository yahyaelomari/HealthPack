package com.yahyaelomari.healthpack.ai.service;

import com.yahyaelomari.healthpack.ai.config.AiProperties;
import com.yahyaelomari.healthpack.ai.repository.DailyLimit;
import com.yahyaelomari.healthpack.ai.repository.QuestionLog;
import java.time.Clock;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Deletes old questions with their answers. Nobody needs them for longer, and they are about somebody's health. */
@Slf4j
@Component
@RequiredArgsConstructor
public class CleanUp {

    private final QuestionLog questions;
    private final DailyLimit limit;
    private final AiProperties properties;
    private final Clock clock;

    @Scheduled(cron = "${healthpack.ai.clean-up-cron}", zone = "${healthpack.ai.zone}")
    @SchedulerLock(name = "delete-old-questions", lockAtMostFor = "10m", lockAtLeastFor = "1m")
    public void deleteOldQuestions() {
        int deleted = questions.deleteAskedBefore(clock.instant().minus(properties.keepQuestions()));
        limit.deleteBefore(LocalDate.now(clock.withZone(properties.zone())));
        log.info("{} old questions are deleted", deleted);
    }
}
