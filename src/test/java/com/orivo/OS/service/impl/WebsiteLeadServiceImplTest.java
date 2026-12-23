package com.orivo.OS.service.impl;

import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.entity.enums.CustomerCountry;
import com.orivo.OS.config.LeadProperties;
import com.orivo.OS.dto.request.WebsiteLeadRequest;
import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.NotificationType;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.entity.enums.ProjectTimeline;
import com.orivo.OS.entity.enums.ProjectType;
import com.orivo.OS.exception.RateLimitedException;
import com.orivo.OS.repository.ProjectLeadRepository;
import com.orivo.OS.dto.event.NotificationEvent;
import com.orivo.OS.service.RequestRateLimiter;
import com.orivo.OS.support.LeadTestData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link WebsiteLeadServiceImpl} (US-107).
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class WebsiteLeadServiceImplTest {

    @Mock
    private ProjectLeadRepository leadRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private WebsiteLeadServiceImpl service() {
        return new WebsiteLeadServiceImpl(leadRepository, new RequestRateLimiter(LeadTestData.CLOCK),
                new LeadProperties(), eventPublisher);
    }

    @Test
    void submit_storesANormalizedNewWebsiteLead_andPublishesWithoutContactData() {
        ArgumentCaptor<ProjectLead> lead = ArgumentCaptor.forClass(ProjectLead.class);
        when(leadRepository.save(lead.capture())).thenAnswer(i -> i.getArgument(0));
        WebsiteLeadRequest request = request();

        service().submit(request, "1.1.1.1");

        assertThat(lead.getValue().getSource()).isEqualTo(ProjectLeadSource.WEBSITE);
        assertThat(lead.getValue().getStatus()).isEqualTo(ProjectLeadStatus.NEW);
        assertThat(lead.getValue().getContactEmail()).isEqualTo("nam@example.com");
        assertThat(lead.getValue().getContactPhone()).isEqualTo("0901234567");
        assertThat(lead.getValue().getTimeline()).isEqualTo(ProjectTimeline.ORIVO_ESTIMATE);
        assertThat(lead.getValue().getName()).isNull();
        ArgumentCaptor<NotificationEvent> event = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().types()).containsExactly(NotificationType.ADMIN_LEAD_CREATED);
        assertThat(event.getValue().projectId()).isNull();
        assertThat(event.getValue().toString()).doesNotContain("example.com", "0901234567");
    }

    @Test
    void submit_honeypot_storesAndPublishesNothing() {
        WebsiteLeadRequest request = request();
        request.setReferralNote("bot");

        service().submit(request, "1.1.1.1");

        verifyNoInteractions(leadRepository, eventPublisher);
    }

    @Test
    void submit_sixthPerHour_is429_honeypotHitsCount() {
        when(leadRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        WebsiteLeadServiceImpl service = service();
        WebsiteLeadRequest bot = request();
        bot.setReferralNote("bot");
        service.submit(bot, "1.1.1.1");
        for (int i = 0; i < 4; i++) {
            service.submit(request(), "1.1.1.1");
        }

        assertThatThrownBy(() -> service.submit(request(), "1.1.1.1"))
                .isInstanceOfSatisfying(RateLimitedException.class,
                        e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(3600));
        service.submit(request(), "2.2.2.2");

        verify(leadRepository, times(5)).save(any());
    }

    private static WebsiteLeadRequest request() {
        WebsiteLeadRequest request = new WebsiteLeadRequest();
        request.setType(ProjectType.WEBSITE);
        request.setDescription("Shop");
        request.setEmail(" Nam@Example.com ");
        request.setPhone(" 0901234567 ");
        return request;
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"NULL, VIETNAM, VND", "VIETNAM, VIETNAM, VND", "GLOBAL, GLOBAL, USD"})
    void submit_storesCountryAndItsDefaultCurrency(String country, CustomerCountry expected,
                                                  BudgetCurrency currency) {
        ArgumentCaptor<ProjectLead> lead = ArgumentCaptor.forClass(ProjectLead.class);
        when(leadRepository.save(lead.capture())).thenAnswer(i -> i.getArgument(0));
        WebsiteLeadRequest request = request();
        request.setCountry(country);

        service().submit(request, "1.1.1.1");

        assertThat(lead.getValue().getCountry()).isEqualTo(expected);
        assertThat(lead.getValue().getBudgetCurrency()).isEqualTo(currency);
    }
}
