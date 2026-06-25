package com.fis.OS.repository;

import com.fis.OS.entity.Project;
import com.fis.OS.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Repository for {@link Project} persistence operations.
 *
 * @author Claude Code
 */
public interface ProjectRepository extends JpaRepository<Project, UUID> {

    /**
     * Finds projects belonging to the given customer with pagination support.
     *
     * @param customer the customer user
     * @param pageable pagination parameters
     * @return a page of projects
     */
    Page<Project> findByCustomer(User customer, Pageable pageable);

    /**
     * Finds all projects belonging to the given customer ordered by creation date descending.
     *
     * @param customer the customer user
     * @return list of projects newest first
     */
    List<Project> findByCustomerOrderByCreatedAtDesc(User customer);

    /**
     * Finds all projects where the given user is the assigned lead, ordered by creation date descending.
     *
     * @param lead the lead user
     * @return list of projects newest first
     */
    List<Project> findByLeadOrderByCreatedAtDesc(User lead);
}
