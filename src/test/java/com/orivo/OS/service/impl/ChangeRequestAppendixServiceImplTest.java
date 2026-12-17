package com.orivo.OS.service.impl;

import com.orivo.OS.dto.event.AppendixGenerationRequestedEvent;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.service.ChangeRequestAppendixService.AppendixFile;
import com.orivo.OS.service.ChangeRequestAppendixTx;
import com.orivo.OS.service.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static com.orivo.OS.service.impl.ChangeRequestActionFixture.assertError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link ChangeRequestAppendixServiceImpl} and {@link AppendixGenerationListener}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ChangeRequestAppendixServiceImplTest {

    @Mock
    private ChangeRequestAppendixTx appendixTx;
    @Mock
    private ChangeRequestRepository changeRequestRepository;
    @Mock
    private StorageService storageService;

    private ChangeRequestAppendixServiceImpl service;
    private ChangeRequest cr;

    @BeforeEach
    void setUp() {
        service = new ChangeRequestAppendixServiceImpl(appendixTx, changeRequestRepository, storageService);
        cr = ChangeRequestActionFixture.changeRequest(ChangeRequestActionFixture.user(),
                ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN);
        cr.getProject().setCode("FP-1");
        cr.setAppendixFileKey("key.pdf");
    }

    @Test
    void generate_delegatesToTheTransaction() {
        UUID actor = UUID.randomUUID();

        service.generate(cr.getId(), actor);

        verify(appendixTx).generateLocked(cr.getId(), actor);
    }

    @Test
    void getPdf_returnsBytesAndFileName() {
        found();
        byte[] bytes = {1};
        when(storageService.getObject("key.pdf"))
                .thenReturn(new StorageService.StoredObject(bytes, "application/pdf"));

        AppendixFile file = service.getPdf(cr.getId());

        assertThat(file.content()).isEqualTo(bytes);
        assertThat(file.fileName()).isEqualTo("FP-1-CR-01-appendix.pdf");
    }

    @Test
    void getPdf_unknownCr_notFound() {
        assertError(() -> service.getPdf(UUID.randomUUID()), ErrorCode.CHANGE_REQUEST_NOT_FOUND);
    }

    @Test
    void getPdf_noKey_appendixNotFound() {
        cr.setAppendixFileKey(" ");
        found();

        assertError(() -> service.getPdf(cr.getId()), ErrorCode.APPENDIX_NOT_FOUND);
        verifyNoInteractions(storageService);
    }

    @Test
    void getPdf_missingObject_appendixNotFound_otherErrorsPassThrough() {
        found();
        when(storageService.getObject("key.pdf"))
                .thenThrow(new AppException(ErrorCode.STORAGE_OBJECT_NOT_FOUND))
                .thenThrow(new AppException(ErrorCode.INTERNAL_ERROR));

        assertError(() -> service.getPdf(cr.getId()), ErrorCode.APPENDIX_NOT_FOUND);
        assertError(() -> service.getPdf(cr.getId()), ErrorCode.INTERNAL_ERROR);
    }

    @Test
    void listener_generatesAndSwallowsFailures() {
        AppendixGenerationListener listener = new AppendixGenerationListener(service);
        UUID actor = UUID.randomUUID();
        doThrow(new AppException(ErrorCode.CONTRACT_GENERATION_FAILED))
                .when(appendixTx).generateLocked(cr.getId(), actor);

        assertThatCode(() -> listener.onAppendixGenerationRequested(
                new AppendixGenerationRequestedEvent(cr.getId(), actor))).doesNotThrowAnyException();

        verify(appendixTx).generateLocked(cr.getId(), actor);
    }

    private void found() {
        when(changeRequestRepository.findById(cr.getId())).thenReturn(Optional.of(cr));
    }
}
