package com.orivo.OS.service.impl;

import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Invoice;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.InvoiceRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.AppTime;
import com.orivo.OS.service.ChangeRequestGuard;
import com.orivo.OS.service.ChangeRequestMapper;
import com.orivo.OS.service.ChangeRequestSigningTx;
import com.orivo.OS.service.ContractSigningTx;
import com.orivo.OS.service.InvoiceNumberAllocator;
import com.orivo.OS.service.InvoiceTerms;
import com.orivo.OS.service.NotificationEvents;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectStateMachine;
import com.orivo.OS.service.SignOverlay;
import com.orivo.OS.service.SignedPdfStore;
import com.orivo.OS.service.StorageKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.UUID;

/**
 * Default {@link ChangeRequestSigningTx} (SD-epic-4 §4.3): customer sign (US-28), identity verification (US-29),
 * Orivo sign + CR deposit invoice (US-30). Only the CR row is locked; the project and its contract are never written
 * (the deposit invoice references the project). Default propagation on purpose (see the interface).
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeRequestSigningTxImpl implements ChangeRequestSigningTx {

    /** Activity suffix after the CR code; never the place or any signer value. */
    static final String CUSTOMER_SIGNED_ACTION = " appendix signed by customer";
    /** Activity suffix of the identity verification (US-29); no values. */
    static final String IDENTITY_VERIFIED_ACTION = " identity verified by Orivo";
    /** Activity suffix of the Orivo signature (US-30); no values. */
    static final String ORIVO_SIGNED_ACTION = " appendix signed by Orivo";

    private final ChangeRequestGuard guard;
    private final ChangeRequestRepository changeRequestRepository;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceNumberAllocator invoiceNumberAllocator;
    private final UserRepository userRepository;
    private final ProjectStateMachine stateMachine;
    private final SignedPdfStore signedPdfStore;
    private final ProjectActivityService projectActivityService;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void customerSign(UUID crId, UUID ownerId, byte[] png, String signPlace) {
        log.info("customerSign - start: cr={}", crId);
        ChangeRequest cr = guard.lockForOwner(crId, ownerId);
        requireStep(cr, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN, "customerSign");
        String key = appendixKey(cr);

        // a new object per signature: until the key is committed the unsigned PDF stays the current one
        String signedKey = StorageKeys.changeRequestAppendix(cr.getProject().getId(), crId);
        signPdf(key, signedKey, new SignOverlay(png, ContractSigningTx.CUSTOMER_SIGN_TOKEN,
                new SignOverlay.TextOverlay(ContractSigningTx.SIGN_PLACE_TOKEN, signPlace)), crId);

        Project project = cr.getProject();
        cr.setAppendixFileKey(signedKey);
        cr.setSignPlace(signPlace);
        cr.setCustomerSignedAt(AppTime.nowUtc(clock));
        stateMachine.transition(cr, ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN,
                ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION);
        changeRequestRepository.save(cr);
        projectActivityService.record(project, project.getCustomer(),
                ChangeRequestMapper.code(cr.getSeq()) + CUSTOMER_SIGNED_ACTION);
        eventPublisher.publishEvent(NotificationEvents.crCustomerSigned(cr, project, ownerId));
        log.info("customerSign - end: cr={}", crId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public boolean verifyIdentity(UUID crId, UUID adminId) {
        log.info("verifyIdentity - start: cr={}", crId);
        ChangeRequest cr = guard.lockForAdmin(crId);
        requireStep(cr, ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION, "verifyIdentity");
        if (cr.getIdentityVerifiedAt() != null) {
            log.info("verifyIdentity - end: cr={} already verified", crId);
            return false;
        }
        User admin = adminId == null ? null : userRepository.findById(adminId).orElse(null);
        if (admin == null) {
            log.warn("verifyIdentity - rejected cr={}: verifying admin not found", crId);
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        cr.setIdentityVerifiedAt(AppTime.nowUtc(clock));
        cr.setIdentityVerifiedBy(admin);
        changeRequestRepository.save(cr);
        projectActivityService.record(cr.getProject(), admin,
                ChangeRequestMapper.code(cr.getSeq()) + IDENTITY_VERIFIED_ACTION);
        log.info("verifyIdentity - end: cr={} verified", crId);
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional
    public void orivoSign(UUID crId, UUID adminId, byte[] png) {
        log.info("orivoSign - start: cr={}", crId);
        ChangeRequest cr = guard.lockForAdmin(crId);
        // a second submit finds step SIGNED -> INVALID_STEP, so at most one deposit invoice per CR
        requireStep(cr, ProjectStep.CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION, "orivoSign");
        if (cr.getIdentityVerifiedAt() == null) {
            log.warn("orivoSign - rejected cr={}: identity not verified", crId);
            throw new AppException(ErrorCode.IDENTITY_NOT_VERIFIED);
        }
        String key = appendixKey(cr);
        User admin = adminId == null ? null : userRepository.findById(adminId).orElse(null);
        if (admin == null) {
            log.warn("orivoSign - rejected cr={}: signing admin not found", crId);
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        // a new object per signature: until the key is committed the unsigned PDF stays the current one
        String signedKey = StorageKeys.changeRequestAppendix(cr.getProject().getId(), crId);
        signPdf(key, signedKey, SignOverlay.image(png, ContractSigningTx.ORIVO_SIGN_TOKEN), crId);

        Project project = cr.getProject();
        cr.setAppendixFileKey(signedKey);
        cr.setOrivoSignedBy(admin);
        cr.setOrivoSignedAt(AppTime.nowUtc(clock));
        // CR step BUILD (US-67); the project step is never touched
        stateMachine.completeContractSigning(cr);
        changeRequestRepository.save(cr);
        createDepositInvoice(cr, project);
        projectActivityService.record(project, admin, ChangeRequestMapper.code(cr.getSeq()) + ORIVO_SIGNED_ACTION);
        log.info("orivoSign - end: cr={} stage={} step={}", crId, cr.getStage(), cr.getStep());
    }

    /**
     * Issues the CR deposit invoice (deposit > 0 only, SD-epic-4 §3 A1): amount = CR deposit (in the CR currency,
     * which is the project currency snapshot), PENDING, due {@link InvoiceTerms#DEPOSIT_DUE_DAYS} days from now,
     * number from {@link InvoiceNumberAllocator} (joins this tx). Publishes {@code INVOICE_CREATED} in-app only.
     */
    private void createDepositInvoice(ChangeRequest cr, Project project) {
        BigDecimal deposit = cr.getDeposit();
        if (deposit == null || deposit.signum() <= 0) {
            log.info("createDepositInvoice - cr={} has no deposit, no invoice", cr.getId());
            return;
        }
        // defensive: the step guard already makes this unreachable; uk_invoices_cr_deposit is the DB safety net
        if (invoiceRepository.findFirstByChangeRequestIdAndKind(cr.getId(), InvoiceKind.DEPOSIT).isPresent()) {
            log.warn("createDepositInvoice - cr={} already has a DEPOSIT invoice, none created", cr.getId());
            return;
        }
        Invoice invoice = Invoice.builder()
                .invoiceNumber(invoiceNumberAllocator.next())
                .project(project)
                .changeRequest(cr)
                .kind(InvoiceKind.DEPOSIT)
                .amount(deposit)
                .status(InvoiceStatus.PENDING)
                .dueAt(AppTime.nowUtc(clock).plusDays(InvoiceTerms.DEPOSIT_DUE_DAYS))
                .build();
        invoiceRepository.save(invoice);
        // delivered to the owner after commit; in-app only because the invoice belongs to a CR
        eventPublisher.publishEvent(NotificationEvents.invoiceCreated(invoice, project));
        log.info("createDepositInvoice - cr={} invoice={}", cr.getId(), invoice.getId());
    }

    private static void requireStep(ChangeRequest cr, ProjectStep expected, String action) {
        if (cr.getStep() != expected) {
            log.warn("{} - rejected cr={} step={}", action, cr.getId(), cr.getStep());
            throw new AppException(ErrorCode.INVALID_STEP);
        }
    }

    private static String appendixKey(ChangeRequest cr) {
        String key = cr.getAppendixFileKey();
        if (key == null || key.isBlank()) {
            log.warn("appendixKey - cr={} has no appendix", cr.getId());
            throw new AppException(ErrorCode.APPENDIX_NOT_FOUND);
        }
        return key;
    }

    private void signPdf(String key, String signedKey, SignOverlay overlay, UUID crId) {
        try {
            signedPdfStore.signAt(key, signedKey, overlay, null);
        } catch (AppException e) {
            if (e.getErrorCode() == ErrorCode.STORAGE_OBJECT_NOT_FOUND) {
                log.warn("signPdf - appendix object missing in storage for cr={}", crId);
                throw new AppException(ErrorCode.APPENDIX_NOT_FOUND, e);
            }
            throw e;
        } catch (RuntimeException e) {
            log.error("signPdf - signing failed for cr={}", crId, e);
            throw new AppException(ErrorCode.CONTRACT_SIGNING_FAILED, e);
        }
    }
}
