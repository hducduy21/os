package com.orivo.OS.service.impl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.payos.PayOS;
import vn.payos.exception.PayOSException;
import vn.payos.service.blocking.v2.paymentRequests.PaymentRequestsService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link PayosLinkCancellerImpl} (US-68).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class PayosLinkCancellerImplTest {

    @Mock
    private PayOS payOsClient;
    @Mock
    private PaymentRequestsService paymentRequests;
    @InjectMocks
    private PayosLinkCancellerImpl canceller;

    @Test
    void cancelsByOrderCodeWithReason() {
        when(payOsClient.paymentRequests()).thenReturn(paymentRequests);

        assertThat(canceller.cancel(123L, "reason")).isTrue();

        verify(paymentRequests).cancel(Long.valueOf(123L), "reason");
    }

    @Test
    void sdkFailureReturnsFalse() {
        when(payOsClient.paymentRequests()).thenReturn(paymentRequests);
        when(paymentRequests.cancel(Long.valueOf(123L), "reason")).thenThrow(new PayOSException("boom"));

        assertThat(canceller.cancel(123L, "reason")).isFalse();
    }

    @Test
    void missingOrderCodeSkipsTheSdk() {
        assertThat(canceller.cancel(null, "reason")).isFalse();

        verifyNoInteractions(payOsClient);
    }
}
