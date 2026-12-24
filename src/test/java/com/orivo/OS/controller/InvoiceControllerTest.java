package com.orivo.OS.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orivo.OS.dto.response.InvoiceResponse;
import com.orivo.OS.dto.response.InvoiceStatsResponse;
import com.orivo.OS.entity.enums.InvoiceKind;
import com.orivo.OS.entity.enums.InvoiceStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.service.InvoiceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link InvoiceController}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class InvoiceControllerTest {

    @Mock
    private InvoiceService invoiceService;

    @InjectMocks
    private InvoiceController invoiceController;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final UUID INVOICE_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID INVOICE_ID_NOT_FOUND = UUID.fromString("99999999-9999-9999-9999-999999999999");

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(invoiceController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    // -------------------------------------------------------------------------
    // GET /api/invoices
    // -------------------------------------------------------------------------

    @Test
    void getMyInvoices_returns200WithList() throws Exception {
        InvoiceResponse invoice = buildInvoiceResponse(INVOICE_ID, InvoiceStatus.PENDING);
        when(invoiceService.getMyInvoices()).thenReturn(List.of(invoice));

        mockMvc.perform(get("/api/invoices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Invoices retrieved successfully"))
                .andExpect(jsonPath("$.data[0].id").value(INVOICE_ID.toString()))
                .andExpect(jsonPath("$.data[0].invoiceNumber").value("INV-2025-0001"));
    }

    @Test
    void getMyInvoices_empty_returns200WithEmptyList() throws Exception {
        when(invoiceService.getMyInvoices()).thenReturn(List.of());

        mockMvc.perform(get("/api/invoices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    // -------------------------------------------------------------------------
    // GET /api/invoices/stats
    // -------------------------------------------------------------------------

    @Test
    void getMyInvoiceStats_returns200WithStats() throws Exception {
        InvoiceStatsResponse stats = InvoiceStatsResponse.builder()
                .totalPaid(new BigDecimal("495"))
                .upcomingAmount(new BigDecimal("995"))
                .totalInvoices(2)
                .upcomingCount(1)
                .build();
        when(invoiceService.getMyInvoiceStats()).thenReturn(stats);

        mockMvc.perform(get("/api/invoices/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Invoice stats retrieved successfully"))
                .andExpect(jsonPath("$.data.totalInvoices").value(2))
                .andExpect(jsonPath("$.data.upcomingCount").value(1));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private InvoiceResponse buildInvoiceResponse(UUID id, InvoiceStatus status) {
        return InvoiceResponse.builder()
                .id(id)
                .invoiceNumber("INV-2025-0001")
                .projectName("Test Project")
                .projectCode("ORV-2025-0001")
                .kind(InvoiceKind.DEPOSIT)
                .amount(new BigDecimal("495"))
                .status(status)
                .build();
    }

    // -------------------------------------------------------------------------
    // POST /api/invoices/{id}/transfer-report
    // -------------------------------------------------------------------------

    @Test
    void reportTransfer_withoutBody_returns200WithWaitingInvoice() throws Exception {
        when(invoiceService.reportTransfer(INVOICE_ID))
                .thenReturn(buildInvoiceResponse(INVOICE_ID, InvoiceStatus.AWAITING_CONFIRMATION));

        mockMvc.perform(post("/api/invoices/" + INVOICE_ID + "/transfer-report"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("AWAITING_CONFIRMATION"));
    }

    @ParameterizedTest
    @CsvSource({
            "PAYMENT_ALREADY_PROCESSED, 409", "INVOICE_CANCELLED, 409", "SWIFT_NOT_CONFIGURED, 409",
            "PAYMENT_METHOD_NOT_AVAILABLE, 400"
    })
    void reportTransfer_serviceError_isMapped(ErrorCode code, int httpStatus) throws Exception {
        when(invoiceService.reportTransfer(INVOICE_ID)).thenThrow(new AppException(code));

        mockMvc.perform(post("/api/invoices/" + INVOICE_ID + "/transfer-report"))
                .andExpect(status().is(httpStatus));
    }

    @Test
    void reportTransfer_isRestrictedToTheInvoiceOwner() throws Exception {
        assertThat(InvoiceController.class.getMethod("reportTransfer", UUID.class)
                .getAnnotation(PreAuthorize.class).value())
                .isEqualTo("@resourceAccess.isInvoiceOwner(#id, authentication)");
    }
}
