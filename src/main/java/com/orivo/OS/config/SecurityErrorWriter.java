package com.orivo.OS.config;

import com.orivo.OS.dto.response.ApiResponse;
import com.orivo.OS.exception.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;

/**
 * Writes the standard error body {@code ApiResponse {success:false, message, code}} directly to
 * the servlet response, for code running outside Spring MVC (servlet filters, the authentication
 * entry point, the access-denied handler), where {@code GlobalExceptionHandler} does not apply.
 *
 * @author Claude Code
 */
@Component
@RequiredArgsConstructor
public class SecurityErrorWriter {

    private final ObjectMapper objectMapper;

    /**
     * Writes the error with the HTTP status of the error code.
     *
     * @param response  the servlet response (must not be committed yet)
     * @param errorCode the error to write; its status and message are used
     * @throws IOException when the body cannot be written
     * @author Claude Code
     */
    public void write(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        response.setStatus(errorCode.getStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), ApiResponse.error(errorCode));
    }
}
