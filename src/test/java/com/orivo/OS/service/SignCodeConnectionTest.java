package com.orivo.OS.service;

import com.orivo.OS.config.SignCodeProperties;
import com.orivo.OS.entity.Contract;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.SigningOtp;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ContractRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.SigningOtpRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Transaction boundaries of the signing codes (US-119): the annotations of {@link SignCodeService} and
 * {@link SigningCodeTx} applied by Spring's transaction interceptor over a counting mock {@link DataSource}. No database
 * connection is held while the code is read from storage or emailed, and a wrong try stays committed when the
 * surrounding transaction rolls back.
 *
 * @author Claude Code
 */
class SignCodeConnectionTest {

    private static final UUID ID = UUID.randomUUID();

    private final List<Connection> opened = new ArrayList<>();
    private int held;

    private final ProjectRepository projectRepository = mock(ProjectRepository.class);
    private final ContractRepository contractRepository = mock(ContractRepository.class);
    private final SigningOtpRepository otpRepository = mock(SigningOtpRepository.class);
    private final StorageService storageService = mock(StorageService.class);
    private final SignCodeMailer mailer = mock(SignCodeMailer.class);
    private final SignCodes signCodes = new SignCodes(new MockEnvironment()
            .withProperty(SignCodes.SECRET_PROPERTY, "a-sign-code-secret-of-32-characters!!"));

    private final User owner = User.builder().email("owner@example.com").build();
    private DataSourceTransactionManager transactionManager;
    private SigningCodeTx signingCodeTx;
    private SignCodeService service;
    private SigningOtp saved;

    @BeforeEach
    void setUp() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenAnswer(invocation -> {
            Connection connection = mock(Connection.class);
            when(connection.getAutoCommit()).thenReturn(true);
            doAnswer(close -> {
                held--;
                return null;
            }).when(connection).close();
            opened.add(connection);
            held++;
            return connection;
        });
        transactionManager = new DataSourceTransactionManager(dataSource);

        owner.setId(UUID.randomUUID());
        Project project = Project.builder().id(ID).name("Shop").customer(owner).status(ProjectStatus.ACTIVE)
                .step(ProjectStep.CONFIRM_CONTRACT_AWAITING_CUSTOMER_SIGN)
                .identityVerifiedAt(LocalDateTime.of(2026, 1, 1, 0, 0)).build();
        Contract contract = new Contract();
        contract.setFileKey("project/x/contract/a.pdf");
        contract.setSignerInfoSubmittedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        when(projectRepository.findById(ID)).thenReturn(Optional.of(project));
        when(contractRepository.findByProjectId(ID)).thenReturn(Optional.of(contract));
        when(otpRepository.saveAndFlush(any())).thenAnswer(invocation -> saved = invocation.getArgument(0));
        when(otpRepository.findByIdForUpdate(any())).thenAnswer(invocation -> Optional.ofNullable(saved));
        NotificationPreferencePolicy preferences = mock(NotificationPreferencePolicy.class);
        when(preferences.of(any())).thenReturn(EffectiveNotificationPreferences.DEFAULTS);

        signingCodeTx = transactional(new SigningCodeTx(projectRepository, contractRepository,
                mock(ChangeRequestGuard.class), otpRepository, preferences, signCodes, new RequestRateLimiter(Clock.systemUTC()), new SignCodeProperties(),
                mock(EntityManager.class), Clock.systemUTC()));
        service = transactional(new SignCodeService(signingCodeTx, mailer, storageService));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void sendForContract_holdsNoConnectionWhileReadingThePdfOrSending(boolean accepted) {
        List<Integer> heldDuringIo = new ArrayList<>();
        when(storageService.getObject(any())).thenAnswer(invocation -> {
            heldDuringIo.add(held);
            return new StorageService.StoredObject(new byte[]{1}, "application/pdf");
        });
        when(mailer.send(any())).thenAnswer(invocation -> {
            heldDuringIo.add(held);
            return accepted;
        });

        if (accepted) {
            service.sendForContract(ID, owner.getId(), "203.0.113.1");
            assertThat(saved.getSentAt()).isNotNull();
        } else {
            assertThatThrownBy(() -> service.sendForContract(ID, owner.getId(), "203.0.113.1"))
                    .isInstanceOf(AppException.class);
            assertThat(saved.getVoidedAt()).isNotNull();
        }

        assertThat(heldDuringIo).containsExactly(0, 0);
        // the database work really ran in transactions, all of them finished
        assertThat(opened).hasSizeGreaterThanOrEqualTo(4);
        assertThat(held).isZero();
    }

    @Test
    void check_wrongTryIsCommittedOnItsOwnEvenWhenTheCallerRollsBack() throws SQLException {
        UUID otpId = UUID.randomUUID();
        SigningOtp otp = SigningOtp.builder().id(otpId).codeHash(signCodes.hash(otpId, "123456"))
                .expiresAt(LocalDateTime.of(2999, 1, 1, 0, 0)).build();
        when(otpRepository.findOpenForUpdate(ID, owner.getId())).thenReturn(Optional.of(otp));
        SigningDocument document = new SigningDocument(ID, null, 0, "key");

        TransactionTemplate caller = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> caller.executeWithoutResult(status -> {
            SigningCodeTx.CodeCheck check = signingCodeTx.check(document, owner.getId(), "000000");
            assertThat(check.error()).isEqualTo(ErrorCode.SIGN_CODE_INVALID);
            throw new IllegalStateException("later failure");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(opened).hasSize(2);
        verify(opened.get(0)).rollback();
        verify(opened.get(0), never()).commit();
        verify(opened.get(1)).commit();
        verify(opened.get(1), never()).rollback();
        assertThat(otp.getFailedAttempts()).isEqualTo(1);
    }

    @SuppressWarnings("unchecked")
    private <T> T transactional(T target) {
        ProxyFactory factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactionManager,
                new AnnotationTransactionAttributeSource()));
        return (T) factory.getProxy();
    }
}
