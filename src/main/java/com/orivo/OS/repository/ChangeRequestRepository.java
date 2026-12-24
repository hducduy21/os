package com.orivo.OS.repository;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.enums.ProjectStep;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Spring Data repository for {@link ChangeRequest} (SD-epic-4-change-request §8).
 *
 * @author Claude Code
 */
public interface ChangeRequestRepository extends JpaRepository<ChangeRequest, UUID> {

    /**
     * Lists the CRs of a project, newest (highest number) first.
     *
     * @param projectId the project id
     * @return the CRs, possibly empty
     */
    List<ChangeRequest> findByProjectIdOrderBySeqDesc(UUID projectId);

    /**
     * Lists the CRs of a project by number ascending (contract documents US-61, progress CR codes US-66).
     *
     * @param projectId the project id
     * @return the CRs, possibly empty
     */
    List<ChangeRequest> findByProjectIdOrderBySeqAsc(UUID projectId);

    /**
     * Tells whether a CR belongs to a project of the given customer.
     *
     * @param id         the CR id
     * @param customerId the customer's user id
     * @return true when the CR exists and the customer owns its project
     */
    boolean existsByIdAndProjectCustomerId(UUID id, UUID customerId);

    /**
     * Finds the CRs whose appendix was generated before US-116 (revision 0) and is not signed (US-118), oldest first.
     * Only CRs whose project allows CR actions.
     *
     * @param steps the steps with an unsigned appendix
     * @return the CR ids, possibly empty
     */
    @Query("""
            select cr.id from ChangeRequest cr
            where cr.status = com.orivo.OS.entity.enums.ChangeRequestStatus.ACTIVE
              and cr.project.status in (com.orivo.OS.entity.enums.ProjectStatus.ACTIVE,
                                        com.orivo.OS.entity.enums.ProjectStatus.COMPLETED)
              and cr.step in :steps and cr.appendixRevision = 0 and cr.appendixFileKey is not null
              and cr.customerSignedAt is null
            order by cr.createdAt, cr.id
            """)
    List<UUID> findIdsWithOutdatedAppendix(@Param("steps") Collection<ProjectStep> steps);

    /**
     * Returns the highest CR number of a project, or 0 when it has none. Callers hold the project row lock so
     * {@code max + 1} is unique ({@code uk_change_requests_project_seq} is the safety net).
     *
     * @param projectId the project id
     * @return the highest seq, 0 if none
     */
    @Query("select coalesce(max(cr.seq), 0) from ChangeRequest cr where cr.project.id = :projectId")
    int findMaxSeqByProjectId(@Param("projectId") UUID projectId);
}
