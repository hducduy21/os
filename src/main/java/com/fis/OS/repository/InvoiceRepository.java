package com.fis.OS.repository;

import com.fis.OS.entity.Invoice;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.InvoiceKind;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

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
     * Finds all invoices for a specific project.
     *
     * @param project the project
     * @return list of invoices for that project
     */
    List<Invoice> findByProject(Project project);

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
     * Tells whether the project already has an invoice of the given kind (BUG-025: at most one DEPOSIT).
     *
     * @param projectId the project ID
     * @param kind      the invoice kind
     * @return true if such an invoice exists
     */
    boolean existsByProjectIdAndKind(UUID projectId, InvoiceKind kind);
}
