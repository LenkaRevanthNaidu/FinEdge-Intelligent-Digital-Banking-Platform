package com.finedge.dayend.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Asks regularly whether a day is over, instead of running once at midnight. A computer that was off at
 * midnight then catches up shortly after it starts. When nothing is left to do, this is one small query.
 */
@Component
@ConditionalOnProperty("finedge.day-end.automatic")
class DayEndScheduler {

    private final DayEndService dayEnd;

    DayEndScheduler(DayEndService dayEnd) {
        this.dayEnd = dayEnd;
    }

    @Scheduled(initialDelayString = "10s", fixedDelayString = "${finedge.day-end.check-interval}")
    void closeFinishedDays() {
        dayEnd.closeFinishedDays();
    }
}
