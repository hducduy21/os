package com.orivo.OS.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.orivo.OS.exception.ErrorCode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Generic API envelope used for all REST responses. Error bodies carry an additive machine-readable
 * {@code code} (the {@link ErrorCode} name, US-11); it is omitted from the JSON when null, so success
 * bodies keep their shape {@code {success, message, data}}.
 *
 * @param <T> type of the response payload
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiResponse<T> {

    private boolean success;
    private String message;
    private T data;

    /** The {@link ErrorCode} name of an error response; null (and not serialized) for success responses. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String code;

    /**
     * Creates a successful response with a payload and message.
     *
     * @param data    the response payload
     * @param message a human-readable success message
     * @param <T>     the payload type
     * @return a success ApiResponse
     */
    public static <T> ApiResponse<T> success(T data, String message) {
        return ApiResponse.<T>builder()
                .success(true)
                .message(message)
                .data(data)
                .build();
    }

    /**
     * Creates an error response with no payload.
     *
     * @param message a human-readable error message
     * @param <T>     the payload type
     * @return an error ApiResponse
     */
    public static <T> ApiResponse<T> error(String message) {
        return ApiResponse.<T>builder()
                .success(false)
                .message(message)
                .build();
    }

    /**
     * Creates an error response for an {@link ErrorCode}: its message and its name as {@code code}, no payload.
     *
     * @param errorCode the error code
     * @param <T>       the payload type
     * @return an error ApiResponse carrying {@code code}
     */
    public static <T> ApiResponse<T> error(ErrorCode errorCode) {
        return error(errorCode, errorCode.getMessage(), null);
    }

    /**
     * Creates an error response for an {@link ErrorCode} with a payload (e.g. {@code fieldErrors}).
     *
     * @param errorCode the error code
     * @param data      the error payload, may be null
     * @param <T>       the payload type
     * @return an error ApiResponse carrying {@code code}
     */
    public static <T> ApiResponse<T> error(ErrorCode errorCode, T data) {
        return error(errorCode, errorCode.getMessage(), data);
    }

    /**
     * Creates an error response for an {@link ErrorCode} with an explicit message (used when the thrown
     * exception carries its own message) and an optional payload.
     *
     * @param errorCode the error code, its name becomes {@code code}
     * @param message   the human-readable error message
     * @param data      the error payload, may be null
     * @param <T>       the payload type
     * @return an error ApiResponse carrying {@code code}
     */
    public static <T> ApiResponse<T> error(ErrorCode errorCode, String message, T data) {
        return ApiResponse.<T>builder()
                .success(false)
                .message(message)
                .data(data)
                .code(errorCode.name())
                .build();
    }
}
