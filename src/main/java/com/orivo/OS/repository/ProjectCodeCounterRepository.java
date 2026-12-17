package com.orivo.OS.repository;

import com.orivo.OS.entity.ProjectCodeCounter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Repository for {@link ProjectCodeCounter}: atomic per-year project code allocation (BUG-060).
 *
 * @author Claude Code
 */
public interface ProjectCodeCounterRepository extends JpaRepository<ProjectCodeCounter, Integer> {

    /**
     * Atomically allocates the next project code sequence for a year: inserts the counter row with 1 or
     * increments it, and returns the new value. Concurrent callers serialize on the counter row until
     * their transaction ends; a rollback also rolls the increment back. Must run inside a read-write
     * transaction.
     *
     * @param year the code year
     * @return the allocated sequence (1 for the first project of the year)
     */
    @Query(value = "INSERT INTO project_code_counters (year, last_seq) "
            + "VALUES (:year, 1) "
            + "ON CONFLICT (year) "
            + "DO UPDATE SET last_seq = project_code_counters.last_seq + 1 "
            + "RETURNING last_seq", nativeQuery = true)
    int next(@Param("year") int year);
}
