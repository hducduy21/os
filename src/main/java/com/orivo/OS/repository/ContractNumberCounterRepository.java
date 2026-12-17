package com.orivo.OS.repository;

import com.orivo.OS.entity.ContractNumberCounter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link ContractNumberCounter}: atomic per (type, year) sequence allocation.
 *
 * @author Claude Code
 */
public interface ContractNumberCounterRepository
        extends JpaRepository<ContractNumberCounter, ContractNumberCounter.Key> {

    /**
     * Atomically allocates the next sequence for a contract type and year (SD-epic-3 §9.1): inserts the
     * counter row with 1 or increments it, and returns the new value. Concurrent callers serialize on the
     * counter row until their transaction ends; a rollback also rolls the increment back. Must run inside a
     * read-write transaction.
     *
     * @param contractType the contract type name, e.g. {@code FIXED_PRICE}
     * @param year         the number year
     * @return the allocated sequence (1 for the first contract of the year)
     */
    @Query(value = "INSERT INTO contract_number_counters (contract_type, year, last_seq) "
            + "VALUES (:contractType, :year, 1) "
            + "ON CONFLICT (contract_type, year) "
            + "DO UPDATE SET last_seq = contract_number_counters.last_seq + 1 "
            + "RETURNING last_seq", nativeQuery = true)
    int next(@Param("contractType") String contractType, @Param("year") int year);
}
