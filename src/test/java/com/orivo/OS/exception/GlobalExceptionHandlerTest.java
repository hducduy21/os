package com.orivo.OS.exception;

import com.orivo.OS.entity.enums.BudgetCurrency;
import com.orivo.OS.dto.response.PointRateChangedData;
import java.math.BigDecimal;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.dto.response.ValidationErrorResponse;
import java.sql.SQLException;
import java.util.Map;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for {@link GlobalExceptionHandler}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerTest {

    @InjectMocks
    private GlobalExceptionHandler handler;

    // -------------------------------------------------------------------------
    // handleRateLimited (US-7)
    // -------------------------------------------------------------------------

    @Test
    void handleRateLimited_returns429WithRetryAfterHeaderAndCode() {
        RateLimitedException ex = new RateLimitedException(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS, 90);

        ResponseEntity<ApiResponse<Void>> response = handler.handleRateLimited(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("90");
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getCode()).isEqualTo("TOO_MANY_LOGIN_ATTEMPTS");
        assertThat(response.getBody().getMessage()).isEqualTo(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS.getMessage());
    }

    @Test
    void rateLimitedException_retryAfterBelowOne_isClampedToOne() {
        assertThat(new RateLimitedException(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS, 0).getRetryAfterSeconds()).isEqualTo(1);
        assertThat(new RateLimitedException(ErrorCode.TOO_MANY_LOGIN_ATTEMPTS, -5).getRetryAfterSeconds()).isEqualTo(1);
    }

    // -------------------------------------------------------------------------
    // handleAppException
    // -------------------------------------------------------------------------

    @Test
    void handleAppException_userNotFound_returns404() {
        AppException ex = new AppException(ErrorCode.USER_NOT_FOUND);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).isEqualTo(ErrorCode.USER_NOT_FOUND.getMessage());
    }

    @Test
    void handleAppException_invalidCredentials_returns401() {
        AppException ex = new AppException(ErrorCode.INVALID_CREDENTIALS);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void handleAppException_emailAlreadyExists_returns409() {
        AppException ex = new AppException(ErrorCode.EMAIL_ALREADY_EXISTS);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void handleAppException_accountBanned_returns403() {
        AppException ex = new AppException(ErrorCode.ACCOUNT_BANNED);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void handleAppException_accountDisabled_returns403() {
        AppException ex = new AppException(ErrorCode.ACCOUNT_DISABLED);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void handleAppException_projectNotFound_returns404() {
        AppException ex = new AppException(ErrorCode.PROJECT_NOT_FOUND);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void handleAppException_invoiceNotFound_returns404() {
        AppException ex = new AppException(ErrorCode.INVOICE_NOT_FOUND);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void handleAppException_notificationNotFound_returns404() {
        AppException ex = new AppException(ErrorCode.NOTIFICATION_NOT_FOUND);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void handleAppException_forbiddenAccess_returns403() {
        AppException ex = new AppException(ErrorCode.FORBIDDEN_ACCESS);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void handleAppException_invalidStageTransition_returns400() {
        AppException ex = new AppException(ErrorCode.INVALID_STAGE_TRANSITION);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void handleAppException_paymentAlreadyProcessed_returns409() {
        AppException ex = new AppException(ErrorCode.PAYMENT_ALREADY_PROCESSED);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void handleAppException_refreshTokenExpired_returns401() {
        AppException ex = new AppException(ErrorCode.REFRESH_TOKEN_EXPIRED);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void handleAppException_bodySuccessFalse() {
        AppException ex = new AppException(ErrorCode.USER_NOT_FOUND);

        ResponseEntity<ApiResponse<Void>> response = handler.handleAppException(ex);

        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getData()).isNull();
    }

    // -------------------------------------------------------------------------
    // handleGenericException
    // -------------------------------------------------------------------------

    @Test
    void handleGenericException_returns500() {
        Exception ex = new RuntimeException("Unexpected error");

        ResponseEntity<ApiResponse<Void>> response = handler.handleGenericException(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    void handleGenericException_bodySuccessFalseWithGenericMessage() {
        Exception ex = new NullPointerException("null pointer");

        ResponseEntity<ApiResponse<Void>> response = handler.handleGenericException(ex);

        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).isEqualTo("An unexpected error occurred");
    }

    @Test
    void handleGenericException_anyException_alwaysReturns500() {
        ResponseEntity<ApiResponse<Void>> r1 = handler.handleGenericException(new IllegalArgumentException("bad arg"));
        ResponseEntity<ApiResponse<Void>> r2 = handler.handleGenericException(new IllegalStateException("bad state"));

        assertThat(r1.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(r2.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    // -------------------------------------------------------------------------
    // framework exceptions mapped to 4xx
    // -------------------------------------------------------------------------

    @Test
    void handleAccessDenied_returns403() {
        assertError(handler.handleAccessDenied(new AccessDeniedException("denied")),
                HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN_ACCESS);
    }

    @Test
    void handleNotReadable_returns400() {
        HttpMessageNotReadableException ex = new HttpMessageNotReadableException(
                "bad json", new MockHttpInputMessage(new byte[0]));

        assertError(handler.handleNotReadable(ex), HttpStatus.BAD_REQUEST, ErrorCode.MALFORMED_REQUEST_BODY);
    }

    @Test
    void handleTypeMismatch_returns400() {
        MethodArgumentTypeMismatchException ex = mock(MethodArgumentTypeMismatchException.class);

        assertError(handler.handleTypeMismatch(ex), HttpStatus.BAD_REQUEST, ErrorCode.INVALID_REQUEST_PARAMETER);
    }

    @Test
    void handleMethodNotSupported_returns405() {
        assertError(handler.handleMethodNotSupported(new HttpRequestMethodNotSupportedException("DELETE")),
                HttpStatus.METHOD_NOT_ALLOWED, ErrorCode.METHOD_NOT_ALLOWED);
    }

    @Test
    void handleNoResource_returns404() {
        NoResourceFoundException ex = mock(NoResourceFoundException.class);

        assertError(handler.handleNoResource(ex), HttpStatus.NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void handleMaxUploadSize_returns400FileTooLarge() {
        assertError(handler.handleMaxUploadSize(new MaxUploadSizeExceededException(20L)),
                HttpStatus.BAD_REQUEST, ErrorCode.FILE_TOO_LARGE);
    }

    @Test
    void handleMultipart_returns400MalformedBody() {
        assertError(handler.handleMultipart(new MultipartException("truncated")),
                HttpStatus.BAD_REQUEST, ErrorCode.MALFORMED_REQUEST_BODY);
    }

    @Test
    void handleMissingPart_returns400MalformedBody() {
        assertError(handler.handleMissingPart(new MissingServletRequestPartException("data")),
                HttpStatus.BAD_REQUEST, ErrorCode.MALFORMED_REQUEST_BODY);
    }

    @Test
    void handleMediaTypeNotSupported_returns415() {
        assertError(handler.handleMediaTypeNotSupported(new HttpMediaTypeNotSupportedException("text/plain")),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    @Test
    void exceptionResolution_picksSpecificMultipartHandlers() {
        ExceptionHandlerMethodResolver resolver = new ExceptionHandlerMethodResolver(GlobalExceptionHandler.class);

        assertThat(resolver.resolveMethod(new MaxUploadSizeExceededException(20L)).getName())
                .isEqualTo("handleMaxUploadSize");
        assertThat(resolver.resolveMethod(new MultipartException("bad")).getName())
                .isEqualTo("handleMultipart");
    }

    @Test
    void handleFieldValidation_returns400WithFieldErrors() {
        FieldValidationException ex = new FieldValidationException("entityUserPosition", "too long");

        ResponseEntity<ApiResponse<ValidationErrorResponse>> response = handler.handleFieldValidation(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).isEqualTo(ErrorCode.VALIDATION_ERROR.getMessage());
        assertThat(response.getBody().getData().getFieldErrors())
                .containsExactly(Map.entry("entityUserPosition", "too long"));
    }

    @Test
    void exceptionResolution_picksFieldValidationHandlerOverAppException() {
        ExceptionHandlerMethodResolver resolver = new ExceptionHandlerMethodResolver(GlobalExceptionHandler.class);

        assertThat(resolver.resolveMethod(new FieldValidationException("f", "m")).getName())
                .isEqualTo("handleFieldValidation");
    }

    @Test
    void handleDataIntegrityViolation_returns409DataConflictWithoutConstraintName() {
        DataIntegrityViolationException ex = new DataIntegrityViolationException("boom",
                new ConstraintViolationException("dup", new SQLException("x"), "uk_users_email"));

        ResponseEntity<ApiResponse<Void>> response = handler.handleDataIntegrityViolation(ex);

        assertError(response, HttpStatus.CONFLICT, ErrorCode.DATA_CONFLICT);
        assertThat(response.getBody().getCode()).isEqualTo("DATA_CONFLICT");
        assertThat(response.getBody().getMessage()).doesNotContain("uk_users_email");
        assertThat(response.getBody().getData()).isNull();
    }

    @Test
    void handleDataIntegrityViolation_userEmailConstraints_return409EmailAlreadyExists() {
        for (String constraint : new String[]{"users_email_key", "ux_users_email_lower"}) {
            DataIntegrityViolationException ex = new DataIntegrityViolationException("boom",
                    new ConstraintViolationException("dup", new SQLException("x"), constraint));

            ResponseEntity<ApiResponse<Void>> response = handler.handleDataIntegrityViolation(ex);

            assertError(response, HttpStatus.CONFLICT, ErrorCode.EMAIL_ALREADY_EXISTS);
            assertThat(response.getBody().getCode()).isEqualTo("EMAIL_ALREADY_EXISTS");
            assertThat(response.getBody().getMessage()).doesNotContain(constraint);
        }
    }

    @Test
    void handleDataIntegrityViolation_unknownConstraint_returns409DataConflict() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleDataIntegrityViolation(new DataIntegrityViolationException("x"));

        assertError(response, HttpStatus.CONFLICT, ErrorCode.DATA_CONFLICT);
        assertThat(response.getBody().getCode()).isEqualTo("DATA_CONFLICT");
    }

    @Test
    void handleMissingParameter_returns400InvalidRequestParameter() {
        assertError(handler.handleMissingParameter(new MissingServletRequestParameterException("q", "String")),
                HttpStatus.BAD_REQUEST, ErrorCode.INVALID_REQUEST_PARAMETER);
    }

    @Test
    void handleGenericException_returns500InternalErrorWithoutCause() {
        ResponseEntity<ApiResponse<Void>> response =
                handler.handleGenericException(new RuntimeException("jdbc:postgresql://secret-host"));

        assertError(response, HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR);
        assertThat(response.getBody().getCode()).isEqualTo("INTERNAL_ERROR");
        assertThat(response.getBody().getMessage()).doesNotContain("secret-host");
    }

    @Test
    void everyHandler_setsCodeToErrorCodeName() {
        assertThat(handler.handleAppException(new AppException(ErrorCode.USER_NOT_FOUND)).getBody().getCode())
                .isEqualTo("USER_NOT_FOUND");
        assertThat(handler.handleFieldValidation(new FieldValidationException("f", "m")).getBody().getCode())
                .isEqualTo("VALIDATION_ERROR");
        assertThat(handler.handleAccessDenied(new AccessDeniedException("d")).getBody().getCode())
                .isEqualTo("FORBIDDEN_ACCESS");
        assertThat(handler.handleMethodNotSupported(new HttpRequestMethodNotSupportedException("PUT")).getBody().getCode())
                .isEqualTo("METHOD_NOT_ALLOWED");
        assertThat(handler.handleMaxUploadSize(new MaxUploadSizeExceededException(1L)).getBody().getCode())
                .isEqualTo("FILE_TOO_LARGE");
        assertThat(handler.handleMediaTypeNotSupported(new HttpMediaTypeNotSupportedException("x")).getBody().getCode())
                .isEqualTo("UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    void exceptionResolution_dataIntegrityNotSwallowedByCatchAll() {
        ExceptionHandlerMethodResolver resolver = new ExceptionHandlerMethodResolver(GlobalExceptionHandler.class);

        assertThat(resolver.resolveMethod(new DataIntegrityViolationException("x")).getName())
                .isEqualTo("handleDataIntegrityViolation");
        assertThat(resolver.resolveMethod(new MissingServletRequestParameterException("q", "String")).getName())
                .isEqualTo("handleMissingParameter");
    }

    // -------------------------------------------------------------------------
    // constraintNameOf
    // -------------------------------------------------------------------------

    @Test
    void constraintNameOf_findsHibernateConstraintInCauseChain() {
        DataIntegrityViolationException ex = new DataIntegrityViolationException("x",
                new RuntimeException(new ConstraintViolationException("m", new SQLException(), "uk_a")));

        assertThat(GlobalExceptionHandler.constraintNameOf(ex)).isEqualTo("uk_a");
    }

    @Test
    void constraintNameOf_noConstraintOrNullName_returnsUnknown() {
        assertThat(GlobalExceptionHandler.constraintNameOf(new DataIntegrityViolationException("x")))
                .isEqualTo("unknown");
        assertThat(GlobalExceptionHandler.constraintNameOf(new DataIntegrityViolationException("x",
                new ConstraintViolationException("m", new SQLException(), null)))).isEqualTo("unknown");
    }

    private void assertError(ResponseEntity<ApiResponse<Void>> response, HttpStatus status, ErrorCode code) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).isEqualTo(code.getMessage());
    }

    // -------------------------------------------------------------------------
    // Bean Validation handlers (US-9)
    // -------------------------------------------------------------------------

    private static org.springframework.validation.FieldError fieldError(String field, String code, String message) {
        return new org.springframework.validation.FieldError("registerRequest", field, "REJECTED-VALUE", false,
                new String[]{code + ".registerRequest." + field, code}, null, message);
    }

    @Test
    void handleMethodArgumentNotValid_returns400WithCodeAndOneReasonPerField() throws Exception {
        org.springframework.validation.BeanPropertyBindingResult binding =
                new org.springframework.validation.BeanPropertyBindingResult(new Object(), "registerRequest");
        binding.addError(fieldError("password", "Size", "must be between 8 and 72 characters"));
        binding.addError(fieldError("password", "Pattern", "second reason"));
        binding.addError(fieldError("email", "Email", "must be a valid email address"));
        binding.addError(fieldError("email", "NotBlank", "is required"));
        org.springframework.web.bind.MethodArgumentNotValidException ex =
                new org.springframework.web.bind.MethodArgumentNotValidException(
                        new org.springframework.core.MethodParameter(
                                GlobalExceptionHandlerTest.class.getDeclaredMethod("dummy", String.class), 0), binding);

        ResponseEntity<ApiResponse<ValidationErrorResponse>> response = handler.handleMethodArgumentNotValid(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        ApiResponse<ValidationErrorResponse> body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.isSuccess()).isFalse();
        assertThat(body.getCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(body.getData().getFieldErrors())
                .containsEntry("password", "must be between 8 and 72 characters")
                .containsEntry("email", "is required")
                .hasSize(2);
        assertThat(body.toString()).doesNotContain("REJECTED-VALUE");
    }

    @Test
    void handleMethodArgumentNotValid_globalError_keyedByObjectName() throws Exception {
        org.springframework.validation.BeanPropertyBindingResult binding =
                new org.springframework.validation.BeanPropertyBindingResult(new Object(), "registerRequest");
        binding.addError(new org.springframework.validation.ObjectError("registerRequest", "object level problem"));
        org.springframework.web.bind.MethodArgumentNotValidException ex =
                new org.springframework.web.bind.MethodArgumentNotValidException(
                        new org.springframework.core.MethodParameter(
                                GlobalExceptionHandlerTest.class.getDeclaredMethod("dummy", String.class), 0), binding);

        ResponseEntity<ApiResponse<ValidationErrorResponse>> response = handler.handleMethodArgumentNotValid(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getData().getFieldErrors()).containsEntry("registerRequest", "object level problem");
    }

    @Test
    void handleHandlerMethodValidation_returns400WithCodeForBeanAndSimpleParameters() throws Exception {
        java.lang.reflect.Method method = GlobalExceptionHandlerTest.class.getDeclaredMethod("dummy", String.class);
        org.springframework.core.MethodParameter parameter = new org.springframework.core.MethodParameter(method, 0);
        parameter.initParameterNameDiscovery(new org.springframework.core.DefaultParameterNameDiscoverer());

        org.springframework.validation.BeanPropertyBindingResult errors =
                new org.springframework.validation.BeanPropertyBindingResult(new Object(), "body");
        errors.addError(fieldError("fullName", "Size", "must be at most 255 characters"));
        org.springframework.validation.method.ParameterErrors bean =
                new org.springframework.validation.method.ParameterErrors(parameter, new Object(), errors, null, null, null);
        org.springframework.validation.method.ParameterValidationResult simple =
                new org.springframework.validation.method.ParameterValidationResult(parameter, "REJECTED-VALUE",
                        java.util.List.of(new org.springframework.context.support.DefaultMessageSourceResolvable(
                                new String[]{"Size.value", "Size"}, null, "must be short")), null, null, null,
                        (r, t) -> null);

        org.springframework.validation.method.MethodValidationResult result = org.springframework.validation.method.MethodValidationResult
                .create(new Object(), method, java.util.List.of(bean, simple));
        org.springframework.web.method.annotation.HandlerMethodValidationException ex =
                new org.springframework.web.method.annotation.HandlerMethodValidationException(result);

        ResponseEntity<ApiResponse<ValidationErrorResponse>> response = handler.handleHandlerMethodValidation(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getCode()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.getBody().getData().getFieldErrors())
                .containsEntry("fullName", "must be at most 255 characters")
                .containsEntry("arg0".equals(parameter.getParameterName()) ? "arg0" : parameter.getParameterName(), "must be short");
        assertThat(response.getBody().toString()).doesNotContain("REJECTED-VALUE");
    }

    @Test
    void putFieldError_keepsFirstReasonUnlessLaterIsRequired() {
        Map<String, String> map = new java.util.LinkedHashMap<>();
        GlobalExceptionHandler.putFieldError(map, "f", fieldError("f", "Size", "first"));
        GlobalExceptionHandler.putFieldError(map, "f", fieldError("f", "Email", "second"));
        assertThat(map).containsEntry("f", "first");

        GlobalExceptionHandler.putFieldError(map, "f", fieldError("f", "NotNull", "is required"));
        assertThat(map).containsEntry("f", "is required");
    }

    @SuppressWarnings("unused")
    private void dummy(String value) {
    }

    @Test
    void handlePointRateChanged_returns409WithTheCurrentRate() {
        PointRateChangedData current = new PointRateChangedData(new BigDecimal("2.50"), BudgetCurrency.USD);

        var response = handler.handlePointRateChanged(new PointRateChangedException(current));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().getData()).isSameAs(current);
    }
}
