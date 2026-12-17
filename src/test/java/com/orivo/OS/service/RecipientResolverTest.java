package com.orivo.OS.service;

import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.Role;
import com.orivo.OS.entity.enums.UserStatus;
import com.orivo.OS.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link RecipientResolver}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class RecipientResolverTest {

    @Mock
    private UserRepository userRepository;
    @InjectMocks
    private RecipientResolver resolver;

    private final NotificationRecipient owner =
            new NotificationRecipient(UUID.randomUUID(), "Owner", UserStatus.ACTIVE);

    @Test
    void ownerType_returnsOwnerEvenWhenActor() {
        assertThat(resolver.resolve(NotificationType.CONTRACT_READY, subject(owner), owner.userId()))
                .containsExactly(owner);
        verifyNoInteractions(userRepository);
    }

    @Test
    void ownerType_withoutSubjectOrOwner_isEmpty() {
        assertThat(resolver.resolve(NotificationType.PAYMENT_RECEIVED, null, null)).isEmpty();
        assertThat(resolver.resolve(NotificationType.PAYMENT_RECEIVED, NotificationSubject.EMPTY, null)).isEmpty();
    }

    @Test
    void adminType_queriesActiveAdminsOnlyExcludesActorAndDeduplicates() {
        User first = admin("First");
        User actor = admin("Actor");
        User second = admin("Second");
        // the ACTIVE filter is the query: inactive and locked admins never come back
        when(userRepository.findByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE))
                .thenReturn(List.of(first, actor, second, first));

        List<NotificationRecipient> result =
                resolver.resolve(NotificationType.ADMIN_CUSTOMER_SIGNED, subject(owner), actor.getId());

        assertThat(result).extracting(NotificationRecipient::userId).containsExactly(first.getId(), second.getId());
    }

    @Test
    void adminType_withoutActor_returnsEveryActiveAdmin() {
        User only = admin("Only");
        when(userRepository.findByRoleAndStatus(Role.ADMIN, UserStatus.ACTIVE)).thenReturn(List.of(only));

        assertThat(resolver.resolve(NotificationType.ADMIN_PROJECT_CREATED, NotificationSubject.EMPTY, null))
                .extracting(NotificationRecipient::fullName).containsExactly("Only");
    }

    private static NotificationSubject subject(NotificationRecipient owner) {
        return new NotificationSubject(UUID.randomUUID(), "ORV-2026-0001", "Shop", null, owner);
    }

    private static User admin(String name) {
        User user = User.builder().email(name + "@example.com").fullName(name).status(UserStatus.ACTIVE).build();
        user.setId(UUID.randomUUID());
        return user;
    }
}
