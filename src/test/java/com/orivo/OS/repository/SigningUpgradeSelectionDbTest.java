package com.orivo.OS.repository;

import com.orivo.OS.service.ChangeRequestAppendixTx;
import com.orivo.OS.support.TestDatabaseGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Database tests of the two selections of the signing flow upgrade (US-118, SD-epic-3 §24.8): which documents are
 * picked, and that a processed or signed one is not picked again. Every test rolls back.
 *
 * @author Claude Code
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SigningUpgradeSelectionDbTest {

    @Value("${spring.datasource.url}")
    private String datasourceUrl;
    @Autowired
    private ChangeRequestRepository changeRequests;
    @Autowired
    private ContractRepository contracts;
    @Autowired
    private JdbcTemplate jdbc;

    private final UUID userId = UUID.randomUUID();
    private int seq;

    @BeforeEach
    void setUp() {
        TestDatabaseGuard.check(datasourceUrl);
        jdbc.update("INSERT INTO users (id, email, password, full_name, role, status, created_at, updated_at) "
                + "VALUES (?, ?, 'x', 'Signing', 'CUSTOMER', 'ACTIVE', now(), now())", userId, userId + "@example.com");
    }

    @Test
    void appendices_onlyUnsignedRevisionZeroOfARunningCrAndProject() {
        UUID project = project("ACTIVE", "BUILD");
        UUID completed = project("COMPLETED", "HANDOVER");
        UUID waitingSign = cr(project, "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "ACTIVE", 0, false);
        UUID waitingVerification = cr(completed, "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION", "ACTIVE", 0, false);
        UUID signed = cr(project, "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION", "ACTIVE", 0, true);
        UUID regenerated = cr(project, "CONFIRM_CONTRACT_AWAITING_IDENTITY_VERIFICATION", "ACTIVE", 1, false);
        UUID withdrawn = cr(project, "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "CANCELLED", 0, false);
        UUID paused = cr(project("PAUSED", "BUILD"), "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN", "ACTIVE", 0, false);

        assertThat(changeRequests.findIdsWithOutdatedAppendix(ChangeRequestAppendixTx.UNSIGNED_STEPS))
                .contains(waitingSign, waitingVerification)
                .doesNotContain(signed, regenerated, withdrawn, paused);

        jdbc.update("UPDATE change_requests SET appendix_revision = 1 WHERE id = ?", waitingSign);
        assertThat(changeRequests.findIdsWithOutdatedAppendix(ChangeRequestAppendixTx.UNSIGNED_STEPS))
                .doesNotContain(waitingSign);
    }

    @Test
    void contracts_onlyUnsignedRevisionZeroWithSignerInformation() {
        UUID waiting = contract("ACTIVE", 0, true);
        UUID noSignerInfo = contract("ACTIVE", 0, false);
        UUID regenerated = contract("ACTIVE", 1, true);
        UUID paused = contract("PAUSED", 0, true);

        assertThat(contracts.findProjectIdsToConfirmAgain())
                .contains(waiting)
                .doesNotContain(noSignerInfo, regenerated, paused);
    }

    private UUID project(String status, String step) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO projects (id, code, name, type, customer_id, status, step, created_at, updated_at) "
                        + "VALUES (?, ?, 'Upgrade', 'WEBSITE', ?, ?, ?, now(), now())", id,
                "U-" + id.toString().substring(0, 8), userId, status, step);
        return id;
    }

    private UUID cr(UUID project, String step, String status, int revision, boolean signed) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO change_requests (id, project_id, seq, title, description, step, status, "
                + "appendix_file_key, appendix_revision, customer_signed_at, created_at, updated_at) "
                + "VALUES (?, ?, ?, 't', 'd', ?, ?, 'k.pdf', ?, " + (signed ? "now()" : "NULL") + ", now(), now())",
                id, project, ++seq, step, status, revision);
        return id;
    }

    private UUID contract(String projectStatus, int revision, boolean signerInfo) {
        UUID project = project(projectStatus, "CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN");
        int number = 900_000 + (++seq);
        jdbc.update("INSERT INTO contracts (id, project_id, contract_type, number_year, number_seq, contract_number, "
                + "file_key, revision, signer_info_submitted_at, created_at, updated_at) "
                + "VALUES (?, ?, 'FIXED_PRICE', 2999, ?, ?, 'k.pdf', ?, " + (signerInfo ? "now()" : "NULL")
                + ", now(), now())", UUID.randomUUID(), project, number, "FP-2999-" + number, revision);
        return project;
    }
}
