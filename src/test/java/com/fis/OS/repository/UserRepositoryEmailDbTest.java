package com.fis.OS.repository;

import com.fis.OS.dto.request.RegisterRequest;
import com.fis.OS.entity.User;
import com.fis.OS.exception.AppException;
import com.fis.OS.exception.ErrorCode;
import com.fis.OS.service.AuthService;
import com.fis.OS.service.ChatService;
import com.fis.OS.service.RefreshTokenService;
import com.fis.OS.support.TestDatabaseGuard;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Database tests (throwaway test DB, profile {@code test}) for case-insensitive emails (BUG-063):
 * the {@code lower(email)} queries of {@link UserRepository} and parallel registration of one email.
 * All rows use the {@code @bug063.test} domain and are removed afterwards. Chat channel and refresh
 * token creation are mocked to keep the rows to {@code users} and {@code notification_preferences}.
 *
 * @author Claude Code
 */
@SpringBootTest
@ActiveProfiles("test")
class UserRepositoryEmailDbTest {

    private static final String DOMAIN = "@bug063.test";

    @Value("${spring.datasource.url}")
    private String datasourceUrl;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private AuthService authService;
    @Autowired
    private JdbcTemplate jdbc;
    @MockitoBean
    private ChatService chatService;
    @MockitoBean
    private RefreshTokenService refreshTokenService;

    @BeforeEach
    void setUp() {
        TestDatabaseGuard.check(datasourceUrl);
        cleanUp();
    }

    @AfterEach
    void cleanUp() {
        String like = "%" + DOMAIN;
        jdbc.update("DELETE FROM notification_preferences WHERE user_id IN "
                + "(SELECT id FROM users WHERE lower(email) LIKE ?)", like);
        jdbc.update("DELETE FROM users WHERE lower(email) LIKE ?", like);
    }

    @Test
    void findByEmail_anyCaseAndSpaces_findsStoredLowerCaseUser() {
        UUID id = insertUser("carol" + DOMAIN, LocalDateTime.of(2026, 1, 1, 0, 0));

        assertThat(userRepository.findByEmail(" CAROL" + DOMAIN.toUpperCase() + " ")).map(User::getId).contains(id);
        assertThat(userRepository.findByEmail("Carol" + DOMAIN)).map(User::getId).contains(id);
        assertThat(userRepository.findByEmail("nobody" + DOMAIN)).isEmpty();
    }

    @Test
    void findByEmail_legacyMixedCaseRow_isFound() {
        UUID id = insertUser("Legacy.User" + DOMAIN, LocalDateTime.of(2025, 1, 1, 0, 0));

        assertThat(userRepository.findByEmail("legacy.user" + DOMAIN)).map(User::getId).contains(id);
    }

    @Test
    void findByEmail_caseVariantDuplicates_exactMatchWinsElseOldest() {
        UUID oldest = insertUser("Dup" + DOMAIN, LocalDateTime.of(2024, 1, 1, 0, 0));
        UUID middle = insertUser("dup" + DOMAIN, LocalDateTime.of(2025, 1, 1, 0, 0));
        UUID newest = insertUser("DUP" + DOMAIN.toUpperCase(), LocalDateTime.of(2026, 1, 1, 0, 0));

        assertThat(userRepository.findByEmail("dup" + DOMAIN)).map(User::getId).contains(middle);
        assertThat(userRepository.findByEmail("DUP" + DOMAIN.toUpperCase())).map(User::getId).contains(newest);
        assertThat(userRepository.findByEmail("Dup" + DOMAIN)).map(User::getId).contains(oldest);
        assertThat(userRepository.findByEmail("dUP" + DOMAIN)).map(User::getId).contains(oldest);
        assertThat(userRepository.findAllByEmailIgnoreCase("dup" + DOMAIN, "dUP" + DOMAIN))
                .extracting(User::getId).containsExactly(oldest, middle, newest);
    }

    @Test
    void existsByEmail_ignoresCaseAndSpaces() {
        insertUser("Erin" + DOMAIN, LocalDateTime.of(2026, 1, 1, 0, 0));

        assertThat(userRepository.existsByEmail(" erin" + DOMAIN.toUpperCase())).isTrue();
        assertThat(userRepository.existsByEmail("erin2" + DOMAIN)).isFalse();
        assertThat(userRepository.existsByEmail(null)).isFalse();
    }

    @Test
    void register_caseVariantAfterFirst_returnsEmailAlreadyExistsAndKeepsOneRow() {
        authService.register(registerRequest("Frank" + DOMAIN));

        assertThat(registerCode("FRANK" + DOMAIN.toUpperCase())).isEqualTo(ErrorCode.EMAIL_ALREADY_EXISTS);
        assertThat(jdbc.queryForObject("SELECT email FROM users WHERE lower(email) = ?", String.class,
                "frank" + DOMAIN)).isEqualTo("frank" + DOMAIN);
    }

    @Test
    void register_parallelSameEmailDifferentCase_exactlyOneSucceeds_restEmailAlreadyExists() throws Exception {
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<ErrorCode>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                String email = (i % 2 == 0 ? "Race" : "rACE") + DOMAIN;
                futures.add(pool.submit(() -> {
                    start.await();
                    return registerCode(email);
                }));
            }
            start.countDown();
            List<ErrorCode> results = new ArrayList<>();
            for (Future<ErrorCode> f : futures) {
                results.add(f.get(60, TimeUnit.SECONDS));
            }

            assertThat(results).filteredOn(r -> r == null).hasSize(1);
            assertThat(results).filteredOn(r -> r != null).hasSize(threads - 1)
                    .allMatch(r -> r == ErrorCode.EMAIL_ALREADY_EXISTS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE lower(email) = ?", Integer.class,
                "race" + DOMAIN)).isEqualTo(1);
    }

    /** Registers and returns null on success, else the {@link AppException} error code. */
    private ErrorCode registerCode(String email) {
        try {
            authService.register(registerRequest(email));
            return null;
        } catch (AppException e) {
            return e.getErrorCode();
        }
    }

    private UUID insertUser(String email, LocalDateTime createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, email, password, full_name, role, status, privacy_policy_accepted, "
                + "created_at) VALUES (?, ?, 'x', 'BUG-063 test', 'CUSTOMER', 'ACTIVE', false, ?)",
                id, email, createdAt);
        return id;
    }

    private static RegisterRequest registerRequest(String email) {
        RegisterRequest req = new RegisterRequest();
        req.setEmail(email);
        req.setPassword("Passw0rd!");
        req.setFullName("BUG-063 test");
        req.setPhone("0912345678");
        req.setCompanyName("Test Corp");
        req.setPrivacyPolicyAccepted(true);
        return req;
    }
}
