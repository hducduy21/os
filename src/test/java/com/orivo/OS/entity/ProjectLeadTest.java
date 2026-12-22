package com.orivo.OS.entity;

import com.orivo.OS.entity.enums.ProjectLeadLinkState;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import com.orivo.OS.support.LeadTestData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.orivo.OS.support.LeadTestData.NOW_UTC;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of the derived link state of {@link ProjectLead}.
 *
 * @author Claude Code
 */
class ProjectLeadTest {

    @Test
    void withoutLinkId_isNone_alsoWhenCancelled() {
        ProjectLead lead = LeadTestData.draft();
        assertThat(lead.linkState(NOW_UTC)).isEqualTo(ProjectLeadLinkState.NONE);
        lead.setStatus(ProjectLeadStatus.CANCELLED);
        assertThat(lead.linkState(NOW_UTC)).isEqualTo(ProjectLeadLinkState.NONE);
    }

    @Test
    void expiresExactlyAtTheExpiryInstant() {
        ProjectLead lead = LeadTestData.shared();
        lead.setLinkExpiresAt(NOW_UTC);

        assertThat(lead.linkState(NOW_UTC.minusNanos(1))).isEqualTo(ProjectLeadLinkState.ACTIVE);
        assertThat(lead.linkState(NOW_UTC)).isEqualTo(ProjectLeadLinkState.EXPIRED);
        lead.setLinkExpiresAt(null);
        assertThat(lead.linkState(NOW_UTC)).isEqualTo(ProjectLeadLinkState.EXPIRED);
    }

    @Test
    void revokedOrCancelled_winsOverExpiry() {
        ProjectLead lead = LeadTestData.shared();
        lead.setLinkExpiresAt(NOW_UTC.minusDays(1));
        lead.setLinkRevokedAt(NOW_UTC);
        assertThat(lead.linkState(NOW_UTC)).isEqualTo(ProjectLeadLinkState.REVOKED);

        lead.setLinkRevokedAt(null);
        lead.setStatus(ProjectLeadStatus.CANCELLED);
        assertThat(lead.linkState(NOW_UTC)).isEqualTo(ProjectLeadLinkState.REVOKED);
    }

    @ParameterizedTest
    @EnumSource(ProjectLeadStatus.class)
    void onlyClaimedAndCancelledAreClosed(ProjectLeadStatus status) {
        assertThat(status.isClosed())
                .isEqualTo(status == ProjectLeadStatus.CLAIMED || status == ProjectLeadStatus.CANCELLED);
    }
}
