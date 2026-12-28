package com.finedge.dayend.domain;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface BankDayRepository extends JpaRepository<BankDay, LocalDate> {

    List<BankDay> findTop100ByOrderByBusinessDateDesc();

    /**
     * Two runs, from two clicks or two servers, take turns. PostgreSQL gives the lock back when the transaction
     * ends, even after a crash. The number only has to be the same everywhere.
     */
    @Query(value = "select 1 from pg_advisory_xact_lock(20261228)", nativeQuery = true)
    int waitForTurn();
}
