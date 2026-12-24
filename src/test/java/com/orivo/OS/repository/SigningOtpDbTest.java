package com.orivo.OS.repository;

import com.orivo.OS.entity.SigningOtp;
import com.orivo.OS.entity.enums.SigningOtpVoidReason;
import com.orivo.OS.support.TestDatabaseGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Database tests (throwaway test DB, profile {@code test}) of the signing code queries and the one-open-code index of
 * migration 070 (US-119). Every test rolls back.
 *
 * @author Claude Code
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SigningOtpDbTest {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 23, 10, 0);

    @Value("${spring.datasource.url}")
    private String datasourceUrl;
    @Autowired
    private SigningOtpRepository codes;
    @Autowired
    private JdbcTemplate jdbc;

    private final UUID userId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        TestDatabaseGuard.check(datasourceUrl);
        jdbc.update("INSERT INTO users (id, email, password, full_name, role, status, created_at, updated_at) "
                + "VALUES (?, ?, 'x', 'Sign Code', 'CUSTOMER', 'ACTIVE', now(), now())", userId, userId + "@example.com");
        jdbc.update("INSERT INTO projects (id, code, name, type, customer_id, status, step, created_at, updated_at) "
                        + "VALUES (?, ?, 'Sign Code', 'WEBSITE', ?, 'ACTIVE', 'CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN', "
                        + "now(), now())", projectId, "T-" + projectId.toString().substring(0, 8), userId);
    }

    @Test
    void openCode_isFoundAndVoided_andFailedSendsDoNotCountForTheCooldown() {
        SigningOtp first = codes.saveAndFlush(code(T0));
        assertThat(codes.findOpenForUpdate(projectId, userId)).contains(first);

        assertThat(codes.voidOpen(projectId, SigningOtpVoidReason.REPLACED, T0)).isEqualTo(1);
        assertThat(codes.findOpenForUpdate(projectId, userId)).isEmpty();

        SigningOtp failed = code(T0.plusMinutes(2));
        failed.markVoid(SigningOtpVoidReason.SEND_FAILED, T0.plusMinutes(2));
        codes.saveAndFlush(failed);
        assertThat(codes.findCreatedAt(projectId, userId, Limit.of(1))).containsExactly(T0);
    }

    @Test
    void secondOpenCodeOfAContract_refusedByTheDatabase() {
        codes.saveAndFlush(code(T0));

        assertThatThrownBy(() -> codes.saveAndFlush(code(T0.plusMinutes(1))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private SigningOtp code(LocalDateTime createdAt) {
        return SigningOtp.builder().id(UUID.randomUUID()).userId(userId).projectId(projectId).documentRevision(1)
                .sourceSha256("a".repeat(64)).codeHash("b".repeat(64)).createdAt(createdAt)
                .expiresAt(createdAt.plusMinutes(10)).build();
    }
}
