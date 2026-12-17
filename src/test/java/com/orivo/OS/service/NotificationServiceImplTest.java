package com.orivo.OS.service;

import com.orivo.OS.dto.response.NotificationResponse;
import com.orivo.OS.entity.Notification;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.NotificationKind;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.NotificationRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.impl.NotificationServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link NotificationServiceImpl}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class NotificationServiceImplTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private NotificationServiceImpl notificationService;

    private static final String EMAIL = "user@example.com";
    private static final UUID NOTIF_ID_1 = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID NOTIF_ID_2 = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID NOTIF_ID_5 = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID NOTIF_ID_NOT_FOUND = UUID.fromString("99999999-9999-9999-9999-999999999999");

    private User user;

    @BeforeEach
    void setUp() {
        user = buildUser(EMAIL);
        var auth = new UsernamePasswordAuthenticationToken(EMAIL, null, Collections.emptyList());
        var ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // -------------------------------------------------------------------------
    // getMyNotifications
    // -------------------------------------------------------------------------

    @Test
    void getMyNotifications_returnsMappedNotifications() {
        Notification n1 = buildNotification(NOTIF_ID_1, false);
        Notification n2 = buildNotification(NOTIF_ID_2, true);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.findByUserOrderByCreatedAtDesc(user)).thenReturn(List.of(n1, n2));

        List<NotificationResponse> result = notificationService.getMyNotifications();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getId()).isEqualTo(NOTIF_ID_1);
        assertThat(result.get(0).isRead()).isFalse();
        assertThat(result.get(1).isRead()).isTrue();
    }

    @Test
    void getMyNotifications_noNotifications_returnsEmptyList() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.findByUserOrderByCreatedAtDesc(user)).thenReturn(Collections.emptyList());

        List<NotificationResponse> result = notificationService.getMyNotifications();

        assertThat(result).isEmpty();
    }

    // -------------------------------------------------------------------------
    // markAsRead
    // -------------------------------------------------------------------------

    @Test
    void markAsRead_ownNotification_marksAndReturns() {
        Notification notification = buildNotification(NOTIF_ID_5, false);
        when(notificationRepository.findById(NOTIF_ID_5)).thenReturn(Optional.of(notification));
        when(notificationRepository.save(notification)).thenReturn(notification);

        notificationService.markAsRead(NOTIF_ID_5);

        assertThat(notification.isRead()).isTrue();
        verify(notificationRepository).save(notification);
    }

    @Test
    void markAsRead_alreadyRead_setsReadAgain() {
        Notification notification = buildNotification(NOTIF_ID_5, true);
        when(notificationRepository.findById(NOTIF_ID_5)).thenReturn(Optional.of(notification));
        when(notificationRepository.save(notification)).thenReturn(notification);

        notificationService.markAsRead(NOTIF_ID_5);

        assertThat(notification.isRead()).isTrue();
        verify(notificationRepository).save(notification);
    }

    @Test
    void markAsRead_notFound_throwsNotificationNotFound() {
        when(notificationRepository.findById(NOTIF_ID_NOT_FOUND)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> notificationService.markAsRead(NOTIF_ID_NOT_FOUND))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOTIFICATION_NOT_FOUND);
    }

    // -------------------------------------------------------------------------
    // markAllAsRead
    // -------------------------------------------------------------------------

    @Test
    void markAllAsRead_setsAllUnreadToRead() {
        Notification n1 = buildNotification(NOTIF_ID_1, false);
        Notification n2 = buildNotification(NOTIF_ID_2, false);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.findByUserAndReadFalse(user)).thenReturn(List.of(n1, n2));

        notificationService.markAllAsRead();

        assertThat(n1.isRead()).isTrue();
        assertThat(n2.isRead()).isTrue();
        verify(notificationRepository).saveAll(List.of(n1, n2));
    }

    @Test
    void markAllAsRead_noUnread_savesEmptyList() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.findByUserAndReadFalse(user)).thenReturn(Collections.emptyList());

        notificationService.markAllAsRead();

        verify(notificationRepository).saveAll(Collections.emptyList());
    }

    // -------------------------------------------------------------------------
    // createNotification
    // -------------------------------------------------------------------------

    @Test
    void createNotification_persistsNewNotification() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        notificationService.createNotification(user, "Payment received", "Your payment was received.",
                NotificationKind.PAYMENT, "Test Project");

        verify(notificationRepository).save(argThat(n ->
                n.getUser().equals(user)
                && "Payment received".equals(n.getTitle())
                && !n.isRead()
                && n.getKind() == NotificationKind.PAYMENT
                && "Test Project".equals(n.getProjectName())));
    }

    @Test
    void createNotification_defaultsReadToFalse() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));

        notificationService.createNotification(user, "Title", "Body", NotificationKind.GENERAL, null);

        verify(notificationRepository).save(argThat(n -> !n.isRead()));
    }

    @Test
    void createNotification_withProjectId_persistsProjectId() {
        UUID projectId = UUID.randomUUID();

        notificationService.createNotification(user, "Contract ready", "Body", NotificationKind.GENERAL,
                "Test Project", projectId);

        verify(notificationRepository).save(argThat(n ->
                projectId.equals(n.getProjectId())
                && n.getUser().equals(user)
                && "Contract ready".equals(n.getTitle())
                && "Body".equals(n.getBody())
                && n.getKind() == NotificationKind.GENERAL
                && "Test Project".equals(n.getProjectName())
                && !n.isRead()));
    }

    @Test
    void createNotification_withoutProjectId_persistsNullProjectId() {
        notificationService.createNotification(user, "Title", "Body", NotificationKind.GENERAL, "Test Project");

        verify(notificationRepository).save(argThat(n -> n.getProjectId() == null));
    }

    // -------------------------------------------------------------------------
    // projectId response mapping
    // -------------------------------------------------------------------------

    @Test
    void getMyNotifications_mapsProjectIdIncludingNull() {
        UUID projectId = UUID.randomUUID();
        Notification linked = buildNotification(NOTIF_ID_1, false);
        linked.setProjectId(projectId);
        Notification unlinked = buildNotification(NOTIF_ID_2, false);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.findByUserOrderByCreatedAtDesc(user)).thenReturn(List.of(linked, unlinked));

        List<NotificationResponse> result = notificationService.getMyNotifications();

        assertThat(result).extracting(NotificationResponse::getProjectId).containsExactly(projectId, null);
    }

    @Test
    void markAsRead_mapsProjectId() {
        UUID projectId = UUID.randomUUID();
        Notification notification = buildNotification(NOTIF_ID_5, false);
        notification.setProjectId(projectId);
        when(notificationRepository.findById(NOTIF_ID_5)).thenReturn(Optional.of(notification));
        when(notificationRepository.save(notification)).thenReturn(notification);

        NotificationResponse result = notificationService.markAsRead(NOTIF_ID_5);

        assertThat(result.getProjectId()).isEqualTo(projectId);
    }

    // -------------------------------------------------------------------------
    // countMyUnread (US-45)
    // -------------------------------------------------------------------------

    @Test
    void countMyUnread_countsOnlyThePrincipalsRows() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.countByUserAndReadFalse(user)).thenReturn(7L);

        assertThat(notificationService.countMyUnread()).isEqualTo(7L);

        verify(notificationRepository).countByUserAndReadFalse(user);
        verifyNoMoreInteractions(notificationRepository);
    }

    @Test
    void countMyUnread_nothingUnread_returnsZero() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.countByUserAndReadFalse(user)).thenReturn(0L);

        assertThat(notificationService.countMyUnread()).isZero();
    }

    @Test
    void countMyUnread_unknownPrincipal_throwsUserNotFoundWithoutCounting() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> notificationService.countMyUnread())
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.USER_NOT_FOUND);
        verifyNoInteractions(notificationRepository);
    }

    // -------------------------------------------------------------------------
    // event field response mapping (US-45)
    // -------------------------------------------------------------------------

    @Test
    void getMyNotifications_mapsEventFields() {
        UUID invoiceId = UUID.randomUUID();
        Map<String, String> params = new LinkedHashMap<>();
        params.put("invoiceNumber", "INV-1");
        params.put("amount", "50000000.00");
        params.put("currency", "VND");
        Notification row = buildNotification(NOTIF_ID_1, false);
        row.setType(NotificationType.PAYMENT_RECEIVED);
        row.setParams(params);
        row.setInvoiceId(invoiceId);
        row.setProjectCode("ORV-001");
        row.setCustomerName("Jane Customer");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.findByUserOrderByCreatedAtDesc(user)).thenReturn(List.of(row));

        NotificationResponse result = notificationService.getMyNotifications().getFirst();

        assertThat(result.getType()).isEqualTo(NotificationType.PAYMENT_RECEIVED);
        assertThat(result.getParams()).containsExactlyEntriesOf(params).isNotSameAs(params);
        assertThat(result.getInvoiceId()).isEqualTo(invoiceId);
        assertThat(result.getProjectCode()).isEqualTo("ORV-001");
        assertThat(result.getCustomerName()).isEqualTo("Jane Customer");
    }

    @Test
    void getMyNotifications_oldRow_hasNullEventFieldsAndKeepsLegacyOnes() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.findByUserOrderByCreatedAtDesc(user))
                .thenReturn(List.of(buildNotification(NOTIF_ID_1, false)));

        NotificationResponse result = notificationService.getMyNotifications().getFirst();

        assertThat(result.getType()).isNull();
        assertThat(result.getParams()).isNull();
        assertThat(result.getInvoiceId()).isNull();
        assertThat(result.getProjectCode()).isNull();
        assertThat(result.getCustomerName()).isNull();
        assertThat(result.getTitle()).isEqualTo("Test Notification");
        assertThat(result.getBody()).isEqualTo("Notification body");
        assertThat(result.getKind()).isEqualTo(NotificationKind.PAYMENT);
    }

    @Test
    void markAsRead_unknownEventType_returnsNullTypeAndKeepsStoredValue() {
        Notification row = buildNotification(NOTIF_ID_5, false);
        row.setEventType("FUTURE_TYPE");
        when(notificationRepository.findById(NOTIF_ID_5)).thenReturn(Optional.of(row));
        when(notificationRepository.save(row)).thenReturn(row);

        NotificationResponse result = notificationService.markAsRead(NOTIF_ID_5);

        assertThat(result.getType()).isNull();
        assertThat(row.getEventType()).isEqualTo("FUTURE_TYPE");
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private User buildUser(String email) {
        return User.builder()
                .id(UUID.randomUUID())
                .email(email)
                .fullName("Test User")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private Notification buildNotification(UUID id, boolean read) {
        return Notification.builder()
                .id(id)
                .user(user)
                .title("Test Notification")
                .body("Notification body")
                .kind(NotificationKind.PAYMENT)
                .projectName("Test Project")
                .read(read)
                .build();
    }
}
