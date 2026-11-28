package ai.caramel.support.web;

import ai.caramel.support.chat.ChatErrorCode;
import ai.caramel.support.chat.ChatFailure;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * JSON error body for failures that happen before a stream starts (contracts/chat-api.openapi.yaml).
 * {@code retryAfterSeconds} is set only for {@code RATE_LIMITED}. {@code field} names the form
 * field a validation error belongs to ({@code email} or {@code password}); only the auth endpoints
 * set it, and it is omitted from the JSON when null (002 contracts/chat-api-auth-changes.md).
 */
public record ApiError(
        ChatErrorCode code,
        String message,
        Integer retryAfterSeconds,
        @JsonInclude(JsonInclude.Include.NON_NULL) String field) {

    /** Existing three-argument form: no form field. */
    public ApiError(ChatErrorCode code, String message, Integer retryAfterSeconds) {
        this(code, message, retryAfterSeconds, null);
    }

    public static ApiError of(ChatErrorCode code) {
        return new ApiError(code, code.userMessage(), null, null);
    }

    public static ApiError of(ChatErrorCode code, String field) {
        return new ApiError(code, code.userMessage(), null, field);
    }

    public static ApiError from(ChatFailure failure) {
        return new ApiError(failure.code(), failure.message(), failure.retryAfterSeconds());
    }
}
