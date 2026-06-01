package com.fis.OS.service;

import com.fis.OS.dto.response.NotificationResponse;
import com.fis.OS.entity.Notification;
import com.fis.OS.entity.User;
import com.fis.OS.entity.enums.NotificationKind;
import com.fis.OS.entity.enums.Role;
import com.fis.OS.entity.enums.UserStatus;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.repository.NotificationRepository;
import com.fis.OS.repository.UserRepository;
import com.fis.OS.service.impl.NotificationServiceImpl;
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
import java.util.List;
import java.util.Optional;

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
    private User user;

    @BeforeEach
    void setUp() {
        user = buildUser(1L, EMAIL);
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
        Notification n1 = buildNotification(1L, false);
        Notification n2 = buildNotification(2L, true);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.findByUserOrderByCreatedAtDesc(user)).thenReturn(List.of(n1, n2));

        List<NotificationResponse> result = notificationService.getMyNotifications();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getId()).isEqualTo(1L);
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
        Notification notification = buildNotification(5L, false);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.findById(5L)).thenReturn(Optional.of(notification));
        when(notificationRepository.save(notification)).thenReturn(notification);

        NotificationResponse result = notificationService.markAsRead(5L);

        assertThat(notification.isRead()).isTrue();
        verify(notificationRepository).save(notification);
    }

    @Test
    void markAsRead_alreadyRead_setsReadAgain() {
        Notification notification = buildNotification(5L, true);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.findById(5L)).thenReturn(Optional.of(notification));
        when(notificationRepository.save(notification)).thenReturn(notification);

        notificationService.markAsRead(5L);

        assertThat(notification.isRead()).isTrue();
        verify(notificationRepository).save(notification);
    }

    @Test
    void markAsRead_notFound_throwsNotificationNotFound() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> notificationService.markAsRead(999L))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.NOTIFICATION_NOT_FOUND);
    }

    @Test
    void markAsRead_belongsToAnotherUser_throwsForbiddenAccess() {
        User other = buildUser(99L, "other@example.com");
        Notification notification = Notification.builder()
                .id(5L)
                .user(other)
                .title("Test")
                .body("Body")
                .kind(NotificationKind.PAYMENT)
                .read(false)
                .build();

        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(notificationRepository.findById(5L)).thenReturn(Optional.of(notification));

        assertThatThrownBy(() -> notificationService.markAsRead(5L))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN_ACCESS);
    }

    // -------------------------------------------------------------------------
    // markAllAsRead
    // -------------------------------------------------------------------------

    @Test
    void markAllAsRead_setsAllUnreadToRead() {
        Notification n1 = buildNotification(1L, false);
        Notification n2 = buildNotification(2L, false);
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

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private User buildUser(Long id, String email) {
        return User.builder()
                .id(id)
                .email(email)
                .fullName("Test User")
                .role(Role.CUSTOMER)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private Notification buildNotification(Long id, boolean read) {
        return Notification.builder()
                .id(id)
                .user(user)
                .title("Test Notification " + id)
                .body("Notification body")
                .kind(NotificationKind.PAYMENT)
                .projectName("Test Project")
                .read(read)
                .build();
    }
}
