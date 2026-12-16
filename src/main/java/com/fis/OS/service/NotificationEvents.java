package com.fis.OS.service;

import com.fis.OS.dto.event.NotificationEvent;
import com.fis.OS.entity.Contract;
import com.fis.OS.entity.Invoice;
import com.fis.OS.entity.Project;
import com.fis.OS.entity.enums.NotificationType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Static factory of {@link NotificationEvent}s, one method per business event (SD-epic-5 §3, §7). Producers call
 * {@code eventPublisher.publishEvent(NotificationEvents.x(...))} inside their transaction after the business write;
 * values are captured here so the dispatcher never touches the producer's entities after the commit. Params never
 * contain ID numbers, signatures, tokens or storage keys.
 *
 * @author Claude Code
 */
public final class NotificationEvents {

    static final String P_AMOUNT = "amount";
    static final String P_CURRENCY = "currency";
    static final String P_INVOICE_NUMBER = "invoiceNumber";
    static final String P_CONTRACT_NUMBER = "contractNumber";

    private NotificationEvents() {
    }

    /**
     * C6 {@code PAYMENT_RECEIVED}: an invoice was paid (admin confirmation or PayOS webhook). Dedup per invoice.
     *
     * @param invoice      the paid invoice
     * @param project      the invoice's project
     * @param actorAdminId the admin who confirmed the payment; null for the webhook
     * @return the event
     */
    public static NotificationEvent paymentReceived(Invoice invoice, Project project, UUID actorAdminId) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put(P_INVOICE_NUMBER, invoice.getInvoiceNumber());
        putMoney(params, invoice.getAmount(), project);
        return event(List.of(NotificationType.PAYMENT_RECEIVED), project.getId(), invoice.getId(), actorAdminId,
                String.valueOf(invoice.getId()), params);
    }

    /**
     * C2 {@code CONTRACT_READY}: the contract was generated for the first time and awaits the customer's signature.
     * Dedup per project.
     *
     * @param project  the project
     * @param contract the project's contract record
     * @return the event
     */
    public static NotificationEvent contractReady(Project project, Contract contract) {
        return event(List.of(NotificationType.CONTRACT_READY), project.getId(), null, null,
                String.valueOf(project.getId()), contractParams(contract));
    }

    /**
     * A3 {@code ADMIN_CUSTOMER_SIGNED}: the customer signed the contract; ACTIVE admins are notified. Dedup per
     * project.
     *
     * @param project    the project
     * @param contract   the project's contract record
     * @param customerId the signing customer (actor)
     * @return the event
     */
    public static NotificationEvent customerSigned(Project project, Contract contract, UUID customerId) {
        return event(List.of(NotificationType.ADMIN_CUSTOMER_SIGNED), project.getId(), null, customerId,
                String.valueOf(project.getId()), contractParams(contract));
    }

    private static Map<String, String> contractParams(Contract contract) {
        Map<String, String> params = new LinkedHashMap<>();
        if (contract != null && contract.getContractNumber() != null) {
            params.put(P_CONTRACT_NUMBER, contract.getContractNumber());
        }
        return params;
    }

    private static void putMoney(Map<String, String> params, BigDecimal amount, Project project) {
        if (amount != null) {
            params.put(P_AMOUNT, amount.toPlainString());
        }
        params.put(P_CURRENCY, ProjectMoney.currencyOf(project).name());
    }

    private static NotificationEvent event(List<NotificationType> types, UUID projectId, UUID invoiceId,
                                           UUID actorUserId, String dedupScope, Map<String, String> params) {
        params.values().removeIf(v -> v == null);
        return new NotificationEvent(UUID.randomUUID(), types, projectId, invoiceId, actorUserId, dedupScope,
                params, Instant.now());
    }
}
