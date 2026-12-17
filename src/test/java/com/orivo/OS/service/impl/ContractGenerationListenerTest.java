package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.ContractGenerationRequestedEvent;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.ContractService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link ContractGenerationListener}. The after-commit behaviour is checked with Spring's
 * event/transaction infrastructure and an in-memory transaction manager (no Spring Boot, no database).
 *
 * @author Claude Code
 */
class ContractGenerationListenerTest {

    private final UUID projectId = UUID.randomUUID();
    private final ContractService contractService = mock(ContractService.class);

    @Test
    void onRequest_delegatesToContractService() {
        new ContractGenerationListener(contractService)
                .onContractGenerationRequested(new ContractGenerationRequestedEvent(projectId));

        verify(contractService).generate(projectId);
    }

    @Test
    void onRequest_generationFails_isSwallowed() {
        doThrow(new AppException(ErrorCode.CONTRACT_GENERATION_FAILED)).when(contractService).generate(projectId);
        ContractGenerationListener listener = new ContractGenerationListener(contractService);

        assertThatCode(() -> listener.onContractGenerationRequested(new ContractGenerationRequestedEvent(projectId)))
                .doesNotThrowAnyException();
    }

    @Test
    void onRequest_precheckRejects_isSwallowed() {
        doThrow(new AppException(ErrorCode.INVALID_STEP)).when(contractService).generate(projectId);
        ContractGenerationListener listener = new ContractGenerationListener(contractService);

        assertThatCode(() -> listener.onContractGenerationRequested(new ContractGenerationRequestedEvent(projectId)))
                .doesNotThrowAnyException();
    }

    @Test
    void afterCommit_failureKeepsThePriceConfirmationCommitted() {
        RecordingTransactionManager txManager = new RecordingTransactionManager();
        // mimics ContractService.generate: the REQUIRES_NEW generateLocked transaction fails and rolls back
        TransactionTemplate generation = new TransactionTemplate(txManager);
        generation.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        doAnswer(invocation -> generation.execute(status -> {
            txManager.log.add("generate");
            throw new AppException(ErrorCode.CONTRACT_TEMPLATE_MISSING);
        })).when(contractService).generate(projectId);

        try (AnnotationConfigApplicationContext context = context()) {
            assertThatCode(() -> new TransactionTemplate(txManager).executeWithoutResult(status -> {
                context.publishEvent(new ContractGenerationRequestedEvent(projectId));
                verifyNoInteractions(contractService);
            })).doesNotThrowAnyException();
        }

        assertThat(txManager.log).containsExactly("begin", "commit", "begin", "generate", "rollback");
    }

    @Test
    void rolledBackPriceConfirmation_neverGenerates() {
        RecordingTransactionManager txManager = new RecordingTransactionManager();

        try (AnnotationConfigApplicationContext context = context()) {
            new TransactionTemplate(txManager).executeWithoutResult(status -> {
                context.publishEvent(new ContractGenerationRequestedEvent(projectId));
                status.setRollbackOnly();
            });
        }

        verifyNoInteractions(contractService);
    }

    private AnnotationConfigApplicationContext context() {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.register(TxEvents.class);
        context.registerBean(ContractGenerationListener.class, () -> new ContractGenerationListener(contractService));
        context.refresh();
        return context;
    }

    @Configuration
    @EnableTransactionManagement
    static class TxEvents {
    }

    /** Transaction manager without a resource that records the transaction boundaries. */
    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        private final List<String> log = new ArrayList<>();

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            log.add("begin");
        }

        @Override
        protected Object doSuspend(Object transaction) {
            return null;
        }

        @Override
        protected void doResume(Object transaction, Object suspendedResources) {
            // nothing to rebind
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            log.add("commit");
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            log.add("rollback");
        }
    }
}
