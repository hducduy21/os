package com.orivo.OS.service;

import com.orivo.OS.entity.enums.IdentityVerificationMethod;
import com.orivo.OS.dto.request.ChangeRequestPriceDecisionRequest;
import com.orivo.OS.dto.request.PriceConfirmationRequest;
import com.orivo.OS.entity.ProjectLinks;
import com.orivo.OS.dto.request.SetChangeRequestPriceRequest;
import com.orivo.OS.dto.request.SetPriceRequest;
import com.orivo.OS.dto.request.UpdateProjectRequest;
import com.orivo.OS.entity.ChangeRequest;
import com.orivo.OS.entity.Project;
import com.orivo.OS.entity.User;
import com.orivo.OS.entity.enums.ChangeRequestStatus;
import com.orivo.OS.entity.enums.PriceDecision;
import com.orivo.OS.entity.enums.ProjectStatus;
import com.orivo.OS.entity.enums.ProjectStep;
import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.repository.ChangeRequestRepository;
import com.orivo.OS.repository.ProjectRepository;
import com.orivo.OS.repository.UserRepository;
import com.orivo.OS.service.impl.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.lang.reflect.Constructor;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;

/**
 * Every write of a project or one of its Change Requests is refused while the project is PAUSED (US-124,
 * SD-epic-13 §3.2), and nothing is saved, published or uploaded. The admin PATCH and the other editable writes of a
 * CANCELLED project answer {@code PROJECT_CANCELLED}.
 *
 * @author Claude Code
 */
class ProjectPausedWriteGuardTest {

    private static final String EMAIL = "admin@example.com";

    /** Every guarded write. */
    enum Write {
        SET_PRICE(f -> {
            SetPriceRequest request = new SetPriceRequest();
            request.setPrice(new BigDecimal("2500"));
            request.setDevelopmentDays(new BigDecimal("30"));
            f.projects().setPrice(f.id, request);
        }),
        PRICE_DECISION(f -> {
            PriceConfirmationRequest request = new PriceConfirmationRequest();
            request.setStatus(PriceDecision.CONFIRMED);
            f.projects().submitPriceDecision(f.id, request);
        }),
        ADVANCE_STAGE(f -> f.projects().advanceStage(f.id)),
        ADMIN_PATCH(f -> f.projects().updateProject(f.id, new UpdateProjectRequest())),
        LINKS(f -> f.projects().updateProjectLinks(f.id, new ProjectLinks())),
        REFERENCES(f -> f.projects().addProjectReferences(f.id, List.of(file()))),
        PROGRESS_UPLOAD(f -> f.create(ProjectProgressServiceImpl.class).upload(f.id, file(), f.userId)),
        BALANCE_INVOICE(f -> f.create(ProjectBalanceInvoiceServiceImpl.class, f.rowLock()).issue(f.id, f.userId)),
        COMPLETE(f -> f.create(ProjectLifecycleServiceImpl.class, f.rowLock()).complete(f.id, f.userId)),
        CONTRACT_GENERATE(f -> f.create(ContractServiceImpl.class).generate(f.id)),
        CONTRACT_GENERATE_LOCKED(f -> f.create(ContractGenerationTxImpl.class).generateLocked(f.id)),
        CONTRACT_REGENERATE(f -> f.create(ContractGenerationTxImpl.class).regenerate(f.id, f.userId, null)),
        CONTRACT_CUSTOMER_SIGN(f -> f.create(ContractSigningTxImpl.class)
                .customerSign(f.id, f.userId, new byte[0], "Hanoi", "123456",
                        com.orivo.OS.service.ClientInfo.of("127.0.0.1", null))),
        CONTRACT_VERIFY_IDENTITY(f -> f.create(ContractSigningTxImpl.class).verifyIdentity(f.id, f.userId,
                new IdentityVerificationInput(IdentityVerificationMethod.OTHER, "n", 1))),
        CONTRACT_ORIVO_SIGN(f -> f.create(ContractSigningTxImpl.class).orivoSign(f.id, f.userId, new byte[0])),
        CR_CREATE_PRECHECK(f -> f.create(ChangeRequestServiceImpl.class)
                .create(f.id, f.userId, "Title", "Description", List.of())),
        CR_CREATE_INSERT(f -> f.create(ChangeRequestCreationTxImpl.class).insert(f.id, f.userId, UUID.randomUUID(),
                new ChangeRequestInput.Text("Title", "Description"), List.of())),
        CR_START_ANALYSIS(f -> f.create(ChangeRequestWorkflowServiceImpl.class, f.guard())
                .startAnalysis(f.crId, f.userId)),
        CR_REJECT(f -> f.create(ChangeRequestWorkflowServiceImpl.class, f.guard())
                .reject(f.crId, f.userId, "no")),
        CR_WITHDRAW(f -> f.create(ChangeRequestWorkflowServiceImpl.class, f.guard()).withdraw(f.crId, f.userId)),
        CR_SET_PRICE(f -> f.create(ChangeRequestPriceServiceImpl.class, f.guard())
                .setPrice(f.crId, f.userId, new SetChangeRequestPriceRequest())),
        CR_PRICE_DECISION(f -> {
            ChangeRequestPriceDecisionRequest request = new ChangeRequestPriceDecisionRequest();
            request.setStatus(PriceDecision.CONFIRMED);
            request.setPrice(BigDecimal.TEN);
            request.setDeposit(BigDecimal.ONE);
            f.create(ChangeRequestPriceServiceImpl.class, f.guard()).decide(f.crId, f.userId, request);
        }),
        CR_APPENDIX(f -> f.create(ChangeRequestAppendixTxImpl.class, f.guard()).generateLocked(f.crId, f.userId)),
        CR_CUSTOMER_SIGN(f -> f.create(ChangeRequestSigningTxImpl.class, f.guard())
                .customerSign(f.crId, f.userId, new byte[0], "Hanoi", "123456",
                        com.orivo.OS.service.ClientInfo.of("127.0.0.1", null))),
        CR_VERIFY_IDENTITY(f -> f.create(ChangeRequestSigningTxImpl.class, f.guard())
                .verifyIdentity(f.crId, f.userId,
                        new IdentityVerificationInput(IdentityVerificationMethod.OTHER, "n", 1))),
        CR_ORIVO_SIGN(f -> f.create(ChangeRequestSigningTxImpl.class, f.guard())
                .orivoSign(f.crId, f.userId, new byte[0])),
        CR_ADVANCE(f -> f.create(ChangeRequestLifecycleServiceImpl.class, f.guard()).advance(f.crId, f.userId)),
        CR_COMPLETE(f -> f.create(ChangeRequestLifecycleServiceImpl.class, f.guard()).complete(f.crId, f.userId)),
        CR_CANCEL(f -> f.create(ChangeRequestLifecycleServiceImpl.class, f.guard())
                .cancel(f.crId, f.userId, "no"));

        private final Consumer<Fixture> call;

        Write(Consumer<Fixture> call) {
            this.call = call;
        }

        private static MockMultipartFile file() {
            return new MockMultipartFile("files", "a.png", "image/png", new byte[]{1});
        }
    }

    @BeforeEach
    void setUp() {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(EMAIL, null, List.of()));
        SecurityContextHolder.setContext(context);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @EnumSource(Write.class)
    void pausedProject_refusesTheWriteAndChangesNothing(Write write) {
        Fixture fixture = new Fixture(ProjectStatus.PAUSED);

        assertThatThrownBy(() -> write.call.accept(fixture))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_PAUSED);

        assertThat(fixture.project.getStatus()).isEqualTo(ProjectStatus.PAUSED);
        assertThat(fixture.project.getStep()).isEqualTo(ProjectStep.BUILD);
        assertThat(fixture.writes()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = Write.class, names = {"ADMIN_PATCH", "LINKS", "REFERENCES", "PROGRESS_UPLOAD",
            "CR_CREATE_PRECHECK", "CR_CREATE_INSERT", "CR_START_ANALYSIS"})
    void cancelledProject_editableWritesAnswerProjectCancelled(Write write) {
        Fixture fixture = new Fixture(ProjectStatus.CANCELLED);

        assertThatThrownBy(() -> write.call.accept(fixture))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.PROJECT_CANCELLED);

        assertThat(fixture.writes()).isEmpty();
    }

    /** One project with one CR; every other collaborator is a fresh mock. */
    private static final class Fixture {

        private final UUID id = UUID.randomUUID();
        private final UUID crId = UUID.randomUUID();
        private final UUID userId = UUID.randomUUID();
        private final Project project;
        private final Map<Class<?>, Object> mocks = new HashMap<>();

        private Fixture(ProjectStatus status) {
            User user = User.builder().id(userId).email(EMAIL).build();
            project = Project.builder().id(id).customer(user).status(status).step(ProjectStep.BUILD).build();
            ChangeRequest cr = ChangeRequest.builder().id(crId).seq(1).project(project)
                    .status(ChangeRequestStatus.ACTIVE).build();
            mocks.put(ProjectRepository.class, mock(ProjectRepository.class, call -> answer(call, project,
                    "findById", "findByIdForUpdate")));
            mocks.put(ChangeRequestRepository.class,
                    mock(ChangeRequestRepository.class, call -> answer(call, cr, "findById")));
            mocks.put(UserRepository.class,
                    mock(UserRepository.class, call -> answer(call, user, "findById", "findByEmail")));
        }

        private static Object answer(InvocationOnMock call, Object found, String... finders) throws Throwable {
            return Arrays.asList(finders).contains(call.getMethod().getName())
                    ? Optional.of(found)
                    : org.mockito.Answers.RETURNS_DEFAULTS.answer(call);
        }

        private ProjectServiceImpl projects() {
            return create(ProjectServiceImpl.class);
        }

        private ProjectRowLock rowLock() {
            return new ProjectRowLock(get(ProjectRepository.class), get(EntityManager.class));
        }

        private ChangeRequestGuard guard() {
            return new ChangeRequestGuard(get(ChangeRequestRepository.class), get(EntityManager.class));
        }

        private <T> T get(Class<T> type) {
            return type.cast(mocks.computeIfAbsent(type, t -> mock(t)));
        }

        /** Builds the service with its largest constructor, using {@code real} where the type matches. */
        private <T> T create(Class<T> type, Object... real) {
            Constructor<?> constructor = Arrays.stream(type.getConstructors())
                    .max(Comparator.comparingInt(Constructor::getParameterCount)).orElseThrow();
            Object[] args = Arrays.stream(constructor.getParameterTypes())
                    .map(parameter -> Arrays.stream(real).filter(parameter::isInstance).findFirst()
                            .orElseGet(() -> get(parameter)))
                    .toArray();
            try {
                return type.cast(constructor.newInstance(args));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        /** Saves, uploads, publications and activity entries made by the call. */
        private List<String> writes() {
            return mocks.values().stream()
                    .flatMap(m -> mockingDetails(m).getInvocations().stream())
                    .map(invocation -> invocation.getMethod().getName())
                    .filter(name -> name.matches("(save|upload|put|delete|publish|record|signAt).*"))
                    .toList();
        }
    }
}
