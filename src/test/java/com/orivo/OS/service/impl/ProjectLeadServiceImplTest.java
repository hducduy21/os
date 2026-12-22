package com.orivo.OS.service.impl;

import com.orivo.OS.dto.request.ProjectLeadRequest;
import com.orivo.OS.dto.response.ProjectLeadDetail;
import com.orivo.OS.dto.response.ProjectLeadPage;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectLeadLinkState;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.entity.enums.ProjectType;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import com.orivo.OS.repository.EmailOutboxRepository;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.ProjectLeadGuard;
import com.orivo.OS.service.ProjectLeadMapper;
import com.orivo.OS.support.LeadTestData;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.orivo.OS.support.LeadTestData.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link ProjectLeadServiceImpl} with the real guard and mapper (US-101, US-102).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class ProjectLeadServiceImplTest {

    @Mock
    private ProjectLeadRepository leadRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private EmailOutboxRepository emailOutboxRepository;
    @Mock
    private EntityManager entityManager;

    private ProjectLeadServiceImpl service;
    private final UUID adminId = UUID.randomUUID();
    private final User admin = User.builder().id(adminId).fullName("Admin").build();

    @BeforeEach
    void setUp() {
        service = new ProjectLeadServiceImpl(leadRepository, userRepository,
                new ProjectLeadMapper(LeadTestData.tokens(), LeadTestData.portalLinks(), emailOutboxRepository,
                        LeadTestData.CLOCK),
                new ProjectLeadGuard(leadRepository, entityManager), LeadTestData.CLOCK);
    }

    @Test
    void create_storesAnAdminDraftWithoutLink() {
        when(userRepository.getReferenceById(adminId)).thenReturn(admin);
        when(leadRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        ProjectLeadDetail detail = service.create(request(), adminId);

        assertThat(detail.getSource()).isEqualTo(ProjectLeadSource.ADMIN);
        assertThat(detail.getStatus()).isEqualTo(ProjectLeadStatus.DRAFT);
        assertThat(detail.getLink().state()).isEqualTo(ProjectLeadLinkState.NONE);
        assertThat(detail.getCreatedByName()).isEqualTo("Admin");
        assertThat(detail.getProjectId()).isNull();
    }

    @Test
    void create_invalid_savesNothing() {
        ProjectLeadRequest request = request();
        request.setContactEmail(null);

        assertThatThrownBy(() -> service.create(request, adminId)).isInstanceOf(FieldValidationException.class);

        verify(leadRepository, never()).save(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void list_ordersNewestFirstThenById() {
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        when(leadRepository.findAll(any(Specification.class), pageable.capture()))
                .thenReturn(new PageImpl<>(List.of(LeadTestData.draft())));

        ProjectLeadPage page = service.list(null, null, "  ", 2, 100);

        assertThat(page.items()).hasSize(1);
        assertThat(page.page()).isEqualTo(2);
        assertThat(page.size()).isEqualTo(100);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(100);
        assertThat(pageable.getValue().getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
    }

    @ParameterizedTest
    @CsvSource({"-1, 20", "0, 0", "0, 101", "2147483647, 100"})
    void list_badPaging_is400(int page, int size) {
        assertThatThrownBy(() -> service.list(null, null, null, page, size))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_REQUEST_PARAMETER));
        verifyNoInteractions(leadRepository);
    }

    @Test
    void list_tooLongSearch_is400() {
        assertThatThrownBy(() -> service.list(null, null, "x".repeat(256), 0, 20)).isInstanceOf(AppException.class);
        verifyNoInteractions(leadRepository);
    }

    @Test
    void get_unknown_is404() {
        UUID id = UUID.randomUUID();
        when(leadRepository.findById(id)).thenReturn(Optional.empty());

        assertCode(() -> service.get(id), ErrorCode.PROJECT_LEAD_NOT_FOUND);
    }

    @Test
    void update_websiteLead_becomesDraft_keepsSource() {
        ProjectLead lead = LeadTestData.draft();
        lead.setSource(ProjectLeadSource.WEBSITE);
        lead.setStatus(ProjectLeadStatus.NEW);
        found(lead);
        saves(lead);

        ProjectLeadDetail detail = service.update(lead.getId(), request(), adminId);

        assertThat(detail.getStatus()).isEqualTo(ProjectLeadStatus.DRAFT);
        assertThat(detail.getSource()).isEqualTo(ProjectLeadSource.WEBSITE);
        assertThat(lead.getUpdatedBy()).isSameAs(admin);
        verify(entityManager).refresh(lead, LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void update_sharedLead_staysSharedWithTheSameLink() {
        ProjectLead lead = LeadTestData.shared();
        UUID linkId = lead.getLinkId();
        found(lead);
        saves(lead);
        ProjectLeadRequest request = request();
        request.setDescription("new");

        ProjectLeadDetail detail = service.update(lead.getId(), request, adminId);

        assertThat(detail.getStatus()).isEqualTo(ProjectLeadStatus.SHARED);
        assertThat(lead.getLinkId()).isEqualTo(linkId);
        assertThat(lead.getDescription()).isEqualTo("new");
    }

    @Test
    void update_sharedLead_cannotLoseDescription() {
        ProjectLead lead = LeadTestData.shared();
        found(lead);

        assertThatThrownBy(() -> service.update(lead.getId(), request(), adminId))
                .isInstanceOfSatisfying(FieldValidationException.class,
                        e -> assertThat(e.getFieldErrors()).containsOnlyKeys("description"));
        assertThat(lead.getDescription()).isEqualTo("An online shop");
        verify(leadRepository, never()).saveAndFlush(any());
    }

    @Test
    void cancel_sharedLead_revokesTheLink() {
        ProjectLead lead = LeadTestData.shared();
        found(lead);
        saves(lead);

        ProjectLeadDetail detail = service.cancel(lead.getId(), adminId);

        assertThat(detail.getStatus()).isEqualTo(ProjectLeadStatus.CANCELLED);
        assertThat(detail.getCancelledAt()).isEqualTo(NOW);
        assertThat(detail.getLink().state()).isEqualTo(ProjectLeadLinkState.REVOKED);
        verify(leadRepository, never()).delete(any(ProjectLead.class));
    }

    @ParameterizedTest
    @CsvSource({"CLAIMED, PROJECT_LEAD_ALREADY_CLAIMED", "CANCELLED, PROJECT_LEAD_CANCELLED"})
    void closedLead_cannotBeUpdatedOrCancelled(ProjectLeadStatus status, ErrorCode code) {
        ProjectLead lead = LeadTestData.draft();
        lead.setStatus(status);
        found(lead);

        assertCode(() -> service.update(lead.getId(), request(), adminId), code);
        assertCode(() -> service.cancel(lead.getId(), adminId), code);
        assertThat(lead.getStatus()).isEqualTo(status);
        verify(leadRepository, never()).saveAndFlush(any());
    }

    @Test
    void update_unknownLead_is404() {
        UUID id = UUID.randomUUID();
        when(leadRepository.findById(id)).thenReturn(Optional.empty());

        assertCode(() -> service.update(id, request(), adminId), ErrorCode.PROJECT_LEAD_NOT_FOUND);
    }

    private void found(ProjectLead lead) {
        when(leadRepository.findById(lead.getId())).thenReturn(Optional.of(lead));
    }

    private void saves(ProjectLead lead) {
        when(userRepository.getReferenceById(adminId)).thenReturn(admin);
        when(leadRepository.saveAndFlush(lead)).thenReturn(lead);
    }

    private static void assertCode(Runnable call, ErrorCode code) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(AppException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private static ProjectLeadRequest request() {
        ProjectLeadRequest request = new ProjectLeadRequest();
        request.setName("Shop");
        request.setType(ProjectType.WEBSITE);
        request.setContactEmail("a@b.com");
        return request;
    }
}
