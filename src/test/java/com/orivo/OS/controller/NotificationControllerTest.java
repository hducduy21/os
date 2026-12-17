package com.orivo.OS.controller;

import com.orivo.OS.dto.response.NotificationResponse;
import com.orivo.OS.entity.enums.NotificationKind;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.GlobalExceptionHandler;
import com.orivo.OS.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link NotificationController}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class NotificationControllerTest {

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private NotificationController notificationController;

    private MockMvc mockMvc;

    private static final UUID NOTIF_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID NOTIF_ID_NOT_FOUND = UUID.fromString("99999999-9999-9999-9999-999999999999");

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(notificationController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    // -------------------------------------------------------------------------
    // GET /api/notifications
    // -------------------------------------------------------------------------

    @Test
    void getMyNotifications_returns200WithList() throws Exception {
        NotificationResponse n = buildNotification(UUID.randomUUID(), false);
        when(notificationService.getMyNotifications()).thenReturn(List.of(n));

        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Notifications retrieved successfully"))
                .andExpect(jsonPath("$.data[0].read").value(false));
    }

    @Test
    void getMyNotifications_empty_returns200WithEmptyList() throws Exception {
        when(notificationService.getMyNotifications()).thenReturn(List.of());

        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    // -------------------------------------------------------------------------
    // PATCH /api/notifications/{id}/read
    // -------------------------------------------------------------------------

    @Test
    void markAsRead_returns200WithUpdatedNotification() throws Exception {
        NotificationResponse n = buildNotification(NOTIF_ID, true);
        when(notificationService.markAsRead(NOTIF_ID)).thenReturn(n);

        mockMvc.perform(patch("/api/notifications/" + NOTIF_ID + "/read"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Notification marked as read"))
                .andExpect(jsonPath("$.data.id").value(NOTIF_ID.toString()))
                .andExpect(jsonPath("$.data.read").value(true));
    }

    @Test
    void markAsRead_notFound_returns404() throws Exception {
        when(notificationService.markAsRead(NOTIF_ID_NOT_FOUND))
                .thenThrow(new AppException(ErrorCode.NOTIFICATION_NOT_FOUND));

        mockMvc.perform(patch("/api/notifications/" + NOTIF_ID_NOT_FOUND + "/read"))
                .andExpect(status().isNotFound());
    }

    @Test
    void markAsRead_belongsToOtherUser_returns403() throws Exception {
        when(notificationService.markAsRead(NOTIF_ID))
                .thenThrow(new AppException(ErrorCode.FORBIDDEN_ACCESS));

        mockMvc.perform(patch("/api/notifications/" + NOTIF_ID + "/read"))
                .andExpect(status().isForbidden());
    }

    // -------------------------------------------------------------------------
    // PATCH /api/notifications/read-all
    // -------------------------------------------------------------------------

    @Test
    void markAllAsRead_returns200() throws Exception {
        doNothing().when(notificationService).markAllAsRead();

        mockMvc.perform(patch("/api/notifications/read-all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("All notifications marked as read"));
    }

    // -------------------------------------------------------------------------
    // projectId serialisation
    // -------------------------------------------------------------------------

    @Test
    void getMyNotifications_serialisesProjectId() throws Exception {
        UUID projectId = UUID.randomUUID();
        NotificationResponse n = NotificationResponse.builder().id(NOTIF_ID).projectId(projectId).build();
        when(notificationService.getMyNotifications()).thenReturn(List.of(n));

        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].projectId").value(projectId.toString()));
    }

    // -------------------------------------------------------------------------
    // GET /api/notifications/unread-count (US-45)
    // -------------------------------------------------------------------------

    @Test
    void getMyUnreadCount_returns200WithCount() throws Exception {
        when(notificationService.countMyUnread()).thenReturn(3L);

        mockMvc.perform(get("/api/notifications/unread-count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Unread count retrieved successfully"))
                .andExpect(jsonPath("$.data.count").value(3));
    }

    @Test
    void getMyUnreadCount_userNotFound_returns404() throws Exception {
        when(notificationService.countMyUnread()).thenThrow(new AppException(ErrorCode.USER_NOT_FOUND));

        mockMvc.perform(get("/api/notifications/unread-count"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getMyNotifications_serialisesEventFields() throws Exception {
        UUID invoiceId = UUID.randomUUID();
        NotificationResponse n = NotificationResponse.builder()
                .id(NOTIF_ID)
                .type(NotificationType.INVOICE_CREATED)
                .params(Map.of("invoiceNumber", "INV-1"))
                .invoiceId(invoiceId)
                .projectCode("ORV-001")
                .customerName("Jane Customer")
                .build();
        when(notificationService.getMyNotifications()).thenReturn(List.of(n));

        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].type").value("INVOICE_CREATED"))
                .andExpect(jsonPath("$.data[0].params.invoiceNumber").value("INV-1"))
                .andExpect(jsonPath("$.data[0].invoiceId").value(invoiceId.toString()))
                .andExpect(jsonPath("$.data[0].projectCode").value("ORV-001"))
                .andExpect(jsonPath("$.data[0].customerName").value("Jane Customer"));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private NotificationResponse buildNotification(UUID id, boolean read) {
        return NotificationResponse.builder()
                .id(id)
                .title("Test Notification")
                .body("Notification body")
                .kind(NotificationKind.PAYMENT)
                .projectName("Test Project")
                .read(read)
                .build();
    }
}
