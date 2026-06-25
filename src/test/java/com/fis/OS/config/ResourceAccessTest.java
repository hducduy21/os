package com.fis.OS.config;

import com.fis.OS.entity.*;
import com.fis.OS.entity.enums.Role;
import com.fis.OS.entity.enums.UserStatus;
import com.fis.OS.repository.ChatChannelMemberRepository;
import com.fis.OS.repository.InvoiceRepository;
import com.fis.OS.repository.NotificationRepository;
import com.fis.OS.repository.ProjectRepository;
import com.fis.OS.repository.ProposalRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ResourceAccess}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ResourceAccessTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProposalRepository proposalRepository;
    @Mock
    private InvoiceRepository invoiceRepository;
    @Mock
    private ChatChannelMemberRepository channelMemberRepository;
    @Mock
    private NotificationRepository notificationRepository;

    @InjectMocks
    private ResourceAccess resourceAccess;

    private static final UUID PROJECT_ID = UUID.randomUUID();
    private static final UUID PROPOSAL_ID = UUID.randomUUID();
    private static final UUID INVOICE_ID = UUID.randomUUID();
    private static final UUID CHANNEL_ID = UUID.randomUUID();
    private static final UUID NOTIFICATION_ID = UUID.randomUUID();

    private User customer;
    private User admin;
    private User otherCustomer;

    @BeforeEach
    void setUp() {
        customer = buildUser("customer@example.com", Role.CUSTOMER);
        admin = buildUser("admin@example.com", Role.ADMIN);
        otherCustomer = buildUser("other@example.com", Role.CUSTOMER);
    }

    // -------------------------------------------------------------------------
    // canAccessProject
    // -------------------------------------------------------------------------

    @Test
    void canAccessProject_admin_returnsTrue() {
        assertThat(resourceAccess.canAccessProject(PROJECT_ID, authFor(admin))).isTrue();
    }

    @Test
    void canAccessProject_owningCustomer_returnsTrue() {
        Project project = buildProject(customer);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertThat(resourceAccess.canAccessProject(PROJECT_ID, authFor(customer))).isTrue();
    }

    @Test
    void canAccessProject_nonOwningCustomer_returnsFalse() {
        Project project = buildProject(customer);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertThat(resourceAccess.canAccessProject(PROJECT_ID, authFor(otherCustomer))).isFalse();
    }

    @Test
    void canAccessProject_projectNotFound_returnsFalse() {
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.empty());

        assertThat(resourceAccess.canAccessProject(PROJECT_ID, authFor(customer))).isFalse();
    }

    // -------------------------------------------------------------------------
    // canAccessProposal
    // -------------------------------------------------------------------------

    @Test
    void canAccessProposal_belongsToAccessibleProject_returnsTrue() {
        Project project = buildProject(customer);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(PROPOSAL_ID))
                .thenReturn(Optional.of(buildProposal(project)));

        assertThat(resourceAccess.canAccessProposal(PROJECT_ID, PROPOSAL_ID, authFor(customer))).isTrue();
    }

    @Test
    void canAccessProposal_belongsToDifferentProject_returnsFalse() {
        Project project = buildProject(customer);
        Project otherProject = Project.builder().id(UUID.randomUUID()).customer(customer).build();
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));
        when(proposalRepository.findById(PROPOSAL_ID))
                .thenReturn(Optional.of(buildProposal(otherProject)));

        assertThat(resourceAccess.canAccessProposal(PROJECT_ID, PROPOSAL_ID, authFor(customer))).isFalse();
    }

    @Test
    void canAccessProposal_callerLacksProjectAccess_returnsFalse() {
        Project project = buildProject(customer);
        when(projectRepository.findById(PROJECT_ID)).thenReturn(Optional.of(project));

        assertThat(resourceAccess.canAccessProposal(PROJECT_ID, PROPOSAL_ID, authFor(otherCustomer))).isFalse();
    }

    // -------------------------------------------------------------------------
    // isInvoiceOwner
    // -------------------------------------------------------------------------

    @Test
    void isInvoiceOwner_ownerCustomer_returnsTrue() {
        Project project = buildProject(customer);
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(buildInvoice(project)));

        assertThat(resourceAccess.isInvoiceOwner(INVOICE_ID, authFor(customer))).isTrue();
    }

    @Test
    void isInvoiceOwner_admin_returnsFalse() {
        // Admins use the dedicated confirmPayment flow, not the customer pay endpoint.
        Project project = buildProject(customer);
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.of(buildInvoice(project)));

        assertThat(resourceAccess.isInvoiceOwner(INVOICE_ID, authFor(admin))).isFalse();
    }

    @Test
    void isInvoiceOwner_invoiceNotFound_returnsFalse() {
        when(invoiceRepository.findById(INVOICE_ID)).thenReturn(Optional.empty());

        assertThat(resourceAccess.isInvoiceOwner(INVOICE_ID, authFor(customer))).isFalse();
    }

    // -------------------------------------------------------------------------
    // isChannelMember
    // -------------------------------------------------------------------------

    @Test
    void isChannelMember_member_returnsTrue() {
        when(channelMemberRepository.existsByChannelIdAndUserEmail(CHANNEL_ID, customer.getEmail()))
                .thenReturn(true);

        assertThat(resourceAccess.isChannelMember(CHANNEL_ID, authFor(customer))).isTrue();
    }

    @Test
    void isChannelMember_nonMember_returnsFalse() {
        when(channelMemberRepository.existsByChannelIdAndUserEmail(CHANNEL_ID, customer.getEmail()))
                .thenReturn(false);

        assertThat(resourceAccess.isChannelMember(CHANNEL_ID, authFor(customer))).isFalse();
    }

    // -------------------------------------------------------------------------
    // isNotificationOwner
    // -------------------------------------------------------------------------

    @Test
    void isNotificationOwner_owner_returnsTrue() {
        Notification notification = Notification.builder().id(NOTIFICATION_ID).user(customer).build();
        when(notificationRepository.findById(NOTIFICATION_ID)).thenReturn(Optional.of(notification));

        assertThat(resourceAccess.isNotificationOwner(NOTIFICATION_ID, authFor(customer))).isTrue();
    }

    @Test
    void isNotificationOwner_differentUser_returnsFalse() {
        Notification notification = Notification.builder().id(NOTIFICATION_ID).user(otherCustomer).build();
        when(notificationRepository.findById(NOTIFICATION_ID)).thenReturn(Optional.of(notification));

        assertThat(resourceAccess.isNotificationOwner(NOTIFICATION_ID, authFor(customer))).isFalse();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private Authentication authFor(User user) {
        return new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
    }

    private User buildUser(String email, Role role) {
        return User.builder()
                .id(UUID.randomUUID())
                .email(email)
                .fullName("Test User")
                .role(role)
                .status(UserStatus.ACTIVE)
                .build();
    }

    private Project buildProject(User owner) {
        return Project.builder().id(PROJECT_ID).customer(owner).build();
    }

    private Proposal buildProposal(Project project) {
        return Proposal.builder().id(PROPOSAL_ID).project(project).build();
    }

    private Invoice buildInvoice(Project project) {
        return Invoice.builder().id(INVOICE_ID).project(project).build();
    }
}
