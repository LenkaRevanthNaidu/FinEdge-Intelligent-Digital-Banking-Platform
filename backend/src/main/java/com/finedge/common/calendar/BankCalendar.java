package com.finedge.common.calendar;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The bank has its own date. It moves on when a day is closed, and in a simulation it can be ahead of the
 * real date. Use it for due dates. Timestamps still come from the Clock.
 */
@Component
public class BankCalendar {

    private final JdbcClient jdbc;
    private final Clock clock;
    private final ZoneId zone;

    BankCalendar(JdbcClient jdbc, Clock clock, @Value("${finedge.transactions.bank-zone}") ZoneId zone) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.zone = zone;
    }

    /** The real date, or a later one when days were closed ahead of time. */
    public LocalDate today() {
        LocalDate real = realToday();
        return lastClosedDay().map(day -> day.plusDays(1)).filter(day -> day.isAfter(real)).orElse(real);
    }

    public LocalDate realToday() {
        return LocalDate.now(clock.withZone(zone));
    }

    /** The day-end module writes this table, once a day is completely finished. */
    public Optional<LocalDate> lastClosedDay() {
        return jdbc.sql("select business_date from bank_days order by business_date desc limit 1")
                .query(LocalDate.class).optional();
    }

    /** The first moment that no longer belongs to this day. */
    public Instant endOf(LocalDate day) {
        return day.plusDays(1).atStartOfDay(zone).toInstant();
    }
}
