package com.fis.OS.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fis.OS.dto.request.PayInvoiceRequest;
import com.fis.OS.dto.response.InvoiceResponse;
import com.fis.OS.dto.response.InvoiceStatsResponse;
import com.fis.OS.entity.enums.InvoiceKind;
import com.fis.OS.entity.enums.InvoiceStatus;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.exception.GlobalExceptionHandler;
import com.fis.OS.service.InvoiceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;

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
        InvoiceResponse invoice = buildInvoiceResponse(1L, InvoiceStatus.PENDING);
        when(invoiceService.getMyInvoices()).thenReturn(List.of(invoice));

        mockMvc.perform(get("/api/invoices"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Invoices retrieved successfully"))
                .andExpect(jsonPath("$.data[0].id").value(1))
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
    // POST /api/invoices/{id}/pay
    // -------------------------------------------------------------------------

    @Test
    void payInvoice_returns200WithUpdatedInvoice() throws Exception {
        InvoiceResponse invoice = buildInvoiceResponse(1L, InvoiceStatus.PAID);
        when(invoiceService.payInvoice(eq(1L), any())).thenReturn(invoice);

        PayInvoiceRequest req = new PayInvoiceRequest();
        req.setPaymentMethod("bank_transfer");

        mockMvc.perform(post("/api/invoices/1/pay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Invoice paid successfully"))
                .andExpect(jsonPath("$.data.status").value("PAID"));
    }

    @Test
    void payInvoice_alreadyPaid_returns409() throws Exception {
        when(invoiceService.payInvoice(eq(1L), any()))
                .thenThrow(new AppException(ErrorCode.PAYMENT_ALREADY_PROCESSED));

        PayInvoiceRequest req = new PayInvoiceRequest();
        req.setPaymentMethod("bank_transfer");

        mockMvc.perform(post("/api/invoices/1/pay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void payInvoice_notFound_returns404() throws Exception {
        when(invoiceService.payInvoice(eq(999L), any()))
                .thenThrow(new AppException(ErrorCode.INVOICE_NOT_FOUND));

        PayInvoiceRequest req = new PayInvoiceRequest();

        mockMvc.perform(post("/api/invoices/999/pay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isNotFound());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private InvoiceResponse buildInvoiceResponse(Long id, InvoiceStatus status) {
        return InvoiceResponse.builder()
                .id(id)
                .invoiceNumber("INV-2025-" + String.format("%04d", id))
                .projectName("Test Project")
                .projectCode("FIS-2025-0001")
                .kind(InvoiceKind.DEPOSIT)
                .amount(new BigDecimal("495"))
                .status(status)
                .build();
    }
}
