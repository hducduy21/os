package com.orivo.OS.repository;

import com.orivo.OS.entity.InvoiceNumberCounter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link InvoiceNumberCounter}: atomic per-year invoice sequence allocation (BUG-020).
 *
 * @author Claude Code
 */
public interface InvoiceNumberCounterRepository extends JpaRepository<InvoiceNumberCounter, Integer> {

    /**
     * Atomically allocates the next invoice sequence for a year: inserts the counter row with 1 or
     * increments it, and returns the new value. Concurrent callers serialize on the counter row until
     * their transaction ends; a rollback also rolls the increment back (no gap). Must run inside a
     * read-write transaction.
     *
     * @param year the number year
     * @return the allocated sequence (1 for the first invoice of the year)
     */
    @Query(value = "INSERT INTO invoice_number_counters (year, last_seq) "
            + "VALUES (:year, 1) "
            + "ON CONFLICT (year) "
            + "DO UPDATE SET last_seq = invoice_number_counters.last_seq + 1 "
            + "RETURNING last_seq", nativeQuery = true)
    int next(@Param("year") int year);
}
