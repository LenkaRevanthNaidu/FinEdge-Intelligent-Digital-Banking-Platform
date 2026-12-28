package com.finedge.dayend.web;

import com.finedge.common.web.CurrentUser;
import com.finedge.dayend.domain.BankDay;
import com.finedge.dayend.service.DayEndService;
import com.finedge.dayend.service.DayEndService.Status;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/day-end")
class DayEndController {

    record CloseRequest(@NotNull LocalDate lastDay) {
    }

    record DayView(LocalDate date, Instant closedAt, boolean automatic, BigDecimal interestAccrued,
                   BigDecimal interestPaid, int instalmentsCollected, BigDecimal amountCollected,
                   int instalmentsOverdue, BigDecimal lateFeesCharged, int failures) {

        static DayView from(BankDay day) {
            return new DayView(day.getId(), day.getClosedAt(), day.getClosedBy() == null, day.getInterestAccrued(),
                    day.getInterestPaid(), day.getInstalmentsCollected(), day.getAmountCollected(),
                    day.getInstalmentsOverdue(), day.getLateFeesCharged(), day.getFailures());
        }
    }

    record StatusView(LocalDate nextDay, LocalDate realToday, boolean simulationEnabled, int maxDaysPerRequest,
                      BigDecimal savingsAnnualRate, List<DayView> closedDays) {

        static StatusView from(Status status) {
            return new StatusView(status.nextDay(), status.realToday(), status.simulationEnabled(),
                    status.maxDaysPerRequest(), status.savingsAnnualRate(),
                    status.closedDays().stream().map(DayView::from).toList());
        }
    }

    private final DayEndService dayEnd;

    DayEndController(DayEndService dayEnd) {
        this.dayEnd = dayEnd;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('REPORT_READ')")
    StatusView status() {
        return StatusView.from(dayEnd.status());
    }

    /** Closes every open day up to and including this one. */
    @PostMapping("/close")
    @PreAuthorize("hasAuthority('DAY_END_RUN')")
    StatusView close(@Valid @RequestBody CloseRequest request, Authentication authentication) {
        return StatusView.from(dayEnd.closeThrough(CurrentUser.id(authentication), request.lastDay()));
    }
}
