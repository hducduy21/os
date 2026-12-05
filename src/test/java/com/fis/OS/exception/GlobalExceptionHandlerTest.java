package com.fis.OS.exception;

import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import com.fis.OS.dto.response.ApiResponse;
import com.fis.OS.dto.response.ValidationErrorResponse;
import java.util.Map;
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

    private void assertError(ResponseEntity<ApiResponse<Void>> response, HttpStatus status, ErrorCode code) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().isSuccess()).isFalse();
        assertThat(response.getBody().getMessage()).isEqualTo(code.getMessage());
    }
}
