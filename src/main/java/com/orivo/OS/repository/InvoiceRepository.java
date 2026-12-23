package com.orivo.OS.repository;

import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.service.PeriodInvoiceTotals;
import com.orivo.OS.service.ProjectAmount;
import com.orivo.OS.service.ReminderCandidate;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Repository for {@link Invoice} persistence operations.
 *
 * @author Claude Code
 */
public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {

    /**
     * Finds all invoices belonging to projects owned by the given customer. The project is fetched
     * eagerly because callers group amounts by project currency (US-32).
     *
     * @param customer the customer user
     * @return list of invoices
     */
    @EntityGraph(attributePaths = "project")
    List<Invoice> findByProjectCustomer(User customer);

    /**
     * Finds all invoices with the given status (US-133).
     *
     * @param status the status
     * @return the matching invoices
     */
    List<Invoice> findByStatus(InvoiceStatus status);

    /**
     * Finds all invoices for a specific project.
     *
     * @param project the project
     * @return list of invoices for that project
     */
    List<Invoice> findByProject(Project project);

    /**
     * Finds the project's own invoices (deposit, final balance), without Change Request invoices (US-122, US-123).
     *
     * @param projectId the project ID
     * @return the project invoices
     */
    List<Invoice> findByProjectIdAndChangeRequestIsNull(UUID projectId);

    /**
     * Finds all invoices for projects owned by the given customer, newest first.
     *
     * @param customer the customer user
     * @return list of invoices newest first
     */
    List<Invoice> findByProjectCustomerOrderByCreatedAtDesc(User customer);

    /**
     * Finds the invoice associated with a given PayOS order code.
     *
     * @param payosOrderCode the PayOS order code
     * @return the matching invoice, if any
     */
    Optional<Invoice> findByPayosOrderCode(Long payosOrderCode);

    /**
     * Finds the period invoice created with a client request id (US-140).
     *
     * @param requestId the client request id
     * @return the invoice, if any
     */
    Optional<Invoice> findByRequestId(UUID requestId);

    /**
     * Finds the period invoices, except CANCELLED ones, that share at least one day with a period (US-140).
     *
     * @param projectId the project ID
     * @param start     first day of the period
     * @param end       last day of the period, inclusive
     * @return the overlapping invoices, oldest period first
     */
    @Query("select i from Invoice i where i.project.id = :projectId "
            + "and i.kind = com.orivo.OS.entity.enums.InvoiceKind.PERIOD "
            + "and i.status <> com.orivo.OS.entity.enums.InvoiceStatus.CANCELLED "
            + "and i.periodStart <= :end and i.periodEnd >= :start order by i.periodStart, i.invoiceNumber")
    List<Invoice> findOverlappingPeriodInvoices(@Param("projectId") UUID projectId, @Param("start") LocalDate start,
                                                @Param("end") LocalDate end);

    /**
     * Tells whether the project already has an invoice of the given kind (BUG-025: at most one DEPOSIT).
     *
     * @param projectId the project ID
     * @param kind      the invoice kind
     * @return true if such an invoice exists
     */
    boolean existsByProjectIdAndKind(UUID projectId, InvoiceKind kind);

    /**
     * Tells whether the project already has an invoice of its own of the given kind, ignoring Change Request
     * invoices (US-30: a CR deposit never blocks the project deposit).
     *
     * @param projectId the project ID
     * @param kind      the invoice kind
     * @return true if a project invoice (no CR) of that kind exists
     */
    boolean existsByProjectIdAndKindAndChangeRequestIsNull(UUID projectId, InvoiceKind kind);

    /**
     * Finds the invoice of the given kind of a Change Request (US-30: the CR deposit invoice, at most one per CR,
     * {@code uk_invoices_cr_deposit}).
     *
     * @param changeRequestId the CR ID
     * @param kind            the invoice kind
     * @return the invoice, if any
     */
    Optional<Invoice> findFirstByChangeRequestIdAndKind(UUID changeRequestId, InvoiceKind kind);

    /**
     * Invoices the reminder job considers (US-54, SD-epic-5 §4.3): PENDING, with a due date before {@code dueBefore},
     * on an ACTIVE project, or a Change Request invoice of a COMPLETED project (US-124), or a period invoice of a
     * CANCELLED project (US-141); the same rule as {@code ReminderStagePolicy.isRemindable}. Oldest due date first.
     *
     * @param status    the invoice status (PENDING)
     * @param dueBefore exclusive upper bound of {@code due_at} (UTC wall time)
     * @return id and due date of each candidate
     */
    @Query("select new com.orivo.OS.service.ReminderCandidate(i.id, i.dueAt) from Invoice i "
            + "where i.status = :status and i.dueAt is not null and i.dueAt < :dueBefore "
            + "and (i.project.status = com.orivo.OS.entity.enums.ProjectStatus.ACTIVE "
            + "or (i.project.status = com.orivo.OS.entity.enums.ProjectStatus.COMPLETED "
            + "and i.changeRequest is not null) "
            + "or (i.project.status = com.orivo.OS.entity.enums.ProjectStatus.CANCELLED "
            + "and i.kind = com.orivo.OS.entity.enums.InvoiceKind.PERIOD)) order by i.dueAt asc")
    List<ReminderCandidate> findReminderCandidates(@Param("status") InvoiceStatus status,
                                                   @Param("dueBefore") LocalDateTime dueBefore);

    /**
     * Loads an invoice together with its project (reminder re-check and send-time guard).
     *
     * @param id the invoice id
     * @return the invoice with its project initialised, if any
     */
    @Query("select i from Invoice i join fetch i.project where i.id = :id")
    Optional<Invoice> findWithProjectById(@Param("id") UUID id);

    /**
     * Sums the issued Change Request invoices of the given kind per project (US-30 dashboard, SD-epic-4 §2.1 Q4):
     * every CR invoice that exists was issued at the Orivo signature, except CANCELLED ones (US-125). One grouped
     * query.
     *
     * @param kind the invoice kind (DEPOSIT)
     * @return one row per project that has such invoices
     */
    @Query("select new com.orivo.OS.service.ProjectAmount(i.project.id, sum(i.amount)) from Invoice i "
            + "where i.changeRequest is not null and i.kind = :kind "
            + "and i.status <> com.orivo.OS.entity.enums.InvoiceStatus.CANCELLED group by i.project.id")
    List<ProjectAmount> sumChangeRequestInvoicesByProject(@Param("kind") InvoiceKind kind);

    /**
     * Sums all issued Change Request invoices per project, whatever their kind (deposit + balance, US-65,
     * SD-epic-4 §15.3), except CANCELLED ones (US-125). One grouped query; used by the admin dashboard
     * {@code totalValue}.
     *
     * @return one row per project that has CR invoices
     */
    @Query("select new com.orivo.OS.service.ProjectAmount(i.project.id, sum(i.amount)) from Invoice i "
            + "where i.changeRequest is not null "
            + "and i.status <> com.orivo.OS.entity.enums.InvoiceStatus.CANCELLED group by i.project.id")
    List<ProjectAmount> sumChangeRequestInvoicesByProject();

    /**
     * Sums the period invoices per project, except CANCELLED ones (US-141, SD-epic-17 §6). One grouped query, so that
     * lists never query per project.
     *
     * @param projectIds the continuous projects; not empty
     * @return one row per project that has such invoices
     */
    @Query("select new com.orivo.OS.service.PeriodInvoiceTotals(i.project.id, count(i), sum(i.storyPoints), "
            + "sum(i.amount), sum(case when i.status = com.orivo.OS.entity.enums.InvoiceStatus.PAID "
            + "then i.amount else 0bd end)) from Invoice i "
            + "where i.project.id in :projectIds and i.kind = com.orivo.OS.entity.enums.InvoiceKind.PERIOD "
            + "and i.status <> com.orivo.OS.entity.enums.InvoiceStatus.CANCELLED group by i.project.id")
    List<PeriodInvoiceTotals> sumPeriodInvoicesByProject(@Param("projectIds") Collection<UUID> projectIds);
}
