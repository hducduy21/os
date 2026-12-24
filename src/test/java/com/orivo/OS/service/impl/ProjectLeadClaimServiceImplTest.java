package com.orivo.OS.service.impl;

import com.orivo.OS.service.ChatService;
import com.orivo.OS.service.ProjectActivityService;
import com.orivo.OS.service.ProjectCodeAllocator;
import com.orivo.OS.repository.ProjectRepository;
import static org.mockito.Mockito.mock;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.dto.response.ProjectInviteClaimResponse;
import com.orivo.OS.entity.FeatureSpec;
import com.orivo.OS.entity.NonFunctionalRequirement;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.ProjectEntityInfo;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.EntityType;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectContractType;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.entity.enums.ProjectTimeline;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.LeadLinkTokens;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.service.ProjectRegistrar;
import com.orivo.OS.support.LeadTestData;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.orivo.OS.support.LeadTestData.NOW_UTC;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ProjectLeadClaimServiceImpl} (US-105).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectLeadClaimServiceImplTest {

    @Mock
    private ProjectLeadRepository leadRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ProjectRegistrar projectRegistrar;
    @Mock
    private EntityManager entityManager;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private final LeadLinkTokens tokens = LeadTestData.tokens();
    private final UUID customerId = UUID.randomUUID();
    private final User customer = User.builder().id(customerId).build();
    private ProjectLeadClaimServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProjectLeadClaimServiceImpl(tokens, leadRepository, userRepository, projectRegistrar,
                entityManager, eventPublisher, LeadTestData.CLOCK);
    }

    @Test
    void claim_copiesEveryRequirementFieldIntoNewObjects() {
        ProjectLead lead = found(full());
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        ArgumentCaptor<Project> captor = ArgumentCaptor.forClass(Project.class);
        UUID projectId = UUID.randomUUID();
        when(projectRegistrar.register(captor.capture(), any())).thenAnswer(i -> {
            Project p = i.getArgument(0);
            p.setId(projectId);
            return p;
        });

        ProjectInviteClaimResponse response = service.claim(token(lead), customerId);

        assertThat(response).isEqualTo(new ProjectInviteClaimResponse(projectId, true));
        Project project = captor.getValue();
        assertThat(project.getName()).isEqualTo("Shop");
        assertThat(project.getType()).isEqualTo(lead.getType());
        assertThat(project.getDescription()).isEqualTo(lead.getDescription());
        assertThat(project.getFeatures()).isEqualTo(lead.getFeatures()).isNotSameAs(lead.getFeatures());
        assertThat(project.getFeatureSpecs()).usingRecursiveComparison().isEqualTo(lead.getFeatureSpecs());
        assertThat(project.getFeatureSpecs().get(0)).isNotSameAs(lead.getFeatureSpecs().get(0));
        assertThat(project.getNonFunctional()).usingRecursiveComparison().isEqualTo(lead.getNonFunctional());
        assertThat(project.getNonFunctional().get(0)).isNotSameAs(lead.getNonFunctional().get(0));
        assertThat(project.getEntity()).usingRecursiveComparison().isEqualTo(lead.getEntity());
        assertThat(project.getEntity()).isNotSameAs(lead.getEntity());
        assertThat(project.getLinks()).usingRecursiveComparison().isEqualTo(lead.getLinks());
        assertThat(project.getLinks()).isNotSameAs(lead.getLinks());
        assertThat(project.getCurrentWebsiteUrl()).isEqualTo("https://a.com");
        assertThat(project.getTimeline()).isEqualTo(ProjectTimeline.LONG_TERM);
        assertThat(project.getBudget()).isEqualByComparingTo("100");
        assertThat(project.getBudgetCurrency()).isEqualTo(BudgetCurrency.USD);
        assertThat(project.getStyleDescription()).isEqualTo("minimal");
        assertThat(project.getStyleReferenceUrl()).isEqualTo("https://s.com");
        assertThat(project.getExpectedUsers()).isEqualTo("100");
        assertThat(project.getContractType()).isEqualTo(ProjectContractType.FIXED_PRICE);
        assertThat(project.getNda()).isTrue();

        assertThat(lead.getStatus()).isEqualTo(ProjectLeadStatus.CLAIMED);
        assertThat(lead.getProject()).isSameAs(project);
        assertThat(lead.getClaimedBy()).isSameAs(customer);
        assertThat(lead.getClaimedAt()).isEqualTo(NOW_UTC);
        verify(entityManager).refresh(lead, LockModeType.PESSIMISTIC_WRITE);

        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().types()).containsExactly(NotificationType.ADMIN_LEAD_CLAIMED);
        assertThat(event.getValue().projectId()).isEqualTo(projectId);
    }

    @Test
    void claim_repeatedBySameCustomer_returnsTheProject_evenAfterExpiry() {
        ProjectLead lead = found(claimed(customer));
        lead.setLinkExpiresAt(NOW_UTC.minusDays(1));

        assertThat(service.claim(token(lead), customerId))
                .isEqualTo(new ProjectInviteClaimResponse(lead.getProject().getId(), false));

        verifyNoInteractions(projectRegistrar, eventPublisher);
    }

    @Test
    void claim_byAnotherCustomer_is409() {
        ProjectLead lead = found(claimed(User.builder().id(UUID.randomUUID()).build()));

        assertCode(() -> service.claim(token(lead), customerId), ErrorCode.PROJECT_LEAD_ALREADY_CLAIMED);

        verifyNoInteractions(projectRegistrar, eventPublisher);
    }

    @Test
    void claim_expired_is410() {
        ProjectLead lead = found(LeadTestData.shared());
        lead.setLinkExpiresAt(NOW_UTC);

        assertCode(() -> service.claim(token(lead), customerId), ErrorCode.PROJECT_INVITE_EXPIRED);

        verifyNoInteractions(projectRegistrar);
    }

    @Test
    void claim_revokedOrCancelled_is404() {
        ProjectLead revoked = found(LeadTestData.shared());
        revoked.setLinkRevokedAt(NOW_UTC);
        assertCode(() -> service.claim(token(revoked), customerId), ErrorCode.PROJECT_INVITE_NOT_AVAILABLE);

        ProjectLead cancelled = found(LeadTestData.shared());
        cancelled.setStatus(ProjectLeadStatus.CANCELLED);
        assertCode(() -> service.claim(token(cancelled), customerId), ErrorCode.PROJECT_INVITE_NOT_AVAILABLE);
    }

    @Test
    void claim_linkRegeneratedWhileWaitingForTheLock_is404() {
        ProjectLead lead = found(LeadTestData.shared());
        String old = token(lead);
        doAnswer(i -> {
            lead.setLinkId(UUID.randomUUID());
            return null;
        }).when(entityManager).refresh(lead, LockModeType.PESSIMISTIC_WRITE);

        assertCode(() -> service.claim(old, customerId), ErrorCode.PROJECT_INVITE_NOT_AVAILABLE);

        verifyNoInteractions(projectRegistrar);
    }

    @Test
    void claim_badOrUnknownToken_is404() {
        assertCode(() -> service.claim(null, customerId), ErrorCode.PROJECT_INVITE_NOT_AVAILABLE);
        assertCode(() -> service.claim("junk", customerId), ErrorCode.PROJECT_INVITE_NOT_AVAILABLE);
        UUID unknown = UUID.randomUUID();
        when(leadRepository.findByLinkId(unknown)).thenReturn(Optional.empty());
        assertCode(() -> service.claim(tokens.issue(unknown), customerId), ErrorCode.PROJECT_INVITE_NOT_AVAILABLE);
    }

    @Test
    void claim_registrationFails_leavesTheLeadOpen() {
        ProjectLead lead = found(LeadTestData.shared());
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(projectRegistrar.register(any(), any())).thenThrow(new IllegalStateException("boom"));

        assertThatThrownBy(() -> service.claim(token(lead), customerId)).isInstanceOf(IllegalStateException.class);

        assertThat(lead.getStatus()).isEqualTo(ProjectLeadStatus.SHARED);
        assertThat(lead.getProject()).isNull();
        verify(leadRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    private ProjectLead claimed(User claimer) {
        ProjectLead lead = LeadTestData.shared();
        lead.setStatus(ProjectLeadStatus.CLAIMED);
        lead.setClaimedBy(claimer);
        lead.setProject(Project.builder().id(UUID.randomUUID()).build());
        return lead;
    }

    private static ProjectLead full() {
        ProjectLead lead = LeadTestData.shared();
        lead.setInternalNotes("notes");
        lead.setFeatures(List.of("Cart"));
        lead.setFeatureSpecs(List.of(FeatureSpec.builder().name("n").description("d").acceptance("a").build()));
        lead.setNonFunctional(List.of(NonFunctionalRequirement.builder().item("i").requirement("r")
                .testMethod("t").build()));
        lead.setCurrentWebsiteUrl("https://a.com");
        lead.setEntity(ProjectEntityInfo.builder().type(EntityType.values()[0]).name("n").phone("p").email("e")
                .address("a").taxId("t").timezone("z").userPosition("u").build());
        ProjectLinks links = new ProjectLinks();
        links.setDesignLink("d");
        links.setDocumentsLink("o");
        links.setRepoLink("r");
        links.setMeetingLink("m");
        links.setBoardLink("b");
        lead.setLinks(links);
        lead.setTimeline(ProjectTimeline.LONG_TERM);
        lead.setBudget(new BigDecimal("100"));
        lead.setBudgetCurrency(BudgetCurrency.USD);
        lead.setStyleDescription("minimal");
        lead.setStyleReferenceUrl("https://s.com");
        lead.setExpectedUsers("100");
        lead.setContractType(ProjectContractType.FIXED_PRICE);
        lead.setNda(true);
        return lead;
    }

    private String token(ProjectLead lead) {
        return tokens.issue(lead.getLinkId());
    }

    private ProjectLead found(ProjectLead lead) {
        when(leadRepository.findByLinkId(lead.getLinkId())).thenReturn(Optional.of(lead));
        return lead;
    }

    private static void assertCode(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(AppException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test
    void claim_projectTakesTheClaimersCountry_andKeepsTheLeadsCurrency() {
        ProjectLead lead = found(LeadTestData.shared());
        lead.setCountry(CustomerCountry.VIETNAM);
        lead.setBudgetCurrency(BudgetCurrency.VND);
        customer.setCountry(CustomerCountry.GLOBAL);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        ProjectRepository projectRepository = mock(ProjectRepository.class);
        ArgumentCaptor<Project> captor = ArgumentCaptor.forClass(Project.class);
        when(projectRepository.save(captor.capture())).thenAnswer(i -> i.getArgument(0));
        ProjectRegistrar registrar = new ProjectRegistrar(projectRepository, mock(ProjectCodeAllocator.class),
                mock(ProjectActivityService.class), mock(ChatService.class));

        new ProjectLeadClaimServiceImpl(tokens, leadRepository, userRepository, registrar, entityManager,
                eventPublisher, LeadTestData.CLOCK).claim(token(lead), customerId);

        assertThat(captor.getValue().getCountry()).isEqualTo(CustomerCountry.GLOBAL);
        assertThat(captor.getValue().getBudgetCurrency()).isEqualTo(BudgetCurrency.VND);
    }
}
