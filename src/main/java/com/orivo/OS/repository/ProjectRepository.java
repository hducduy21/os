package com.orivo.OS.repository;

import com.orivo.OS.entity.enums.ProjectStage;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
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

    /**
     * Finds all projects currently in the given stage (admin list filter, US-31).
     *
     * @param stage the project stage
     * @return list of projects in that stage
     */
    List<Project> findAllByStage(ProjectStage stage);

    /**
     * Loads a project and takes a row lock ({@code SELECT ... FOR UPDATE}) until the surrounding
     * transaction ends, so concurrent contract actions on the same project run one after another.
     *
     * @param id the project ID
     * @return the locked project, if it exists
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Project p where p.id = :id")
    Optional<Project> findByIdForUpdate(@Param("id") UUID id);
}
