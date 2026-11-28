package ai.caramel.support.auth;

import ai.caramel.support.chat.ChatErrorCode;

/**
 * A failure in sign-up or sign-in that the auth controller answers with an {@link
 * ai.caramel.support.web.ApiError} (002 contracts/auth-api.openapi.yaml). It carries the error code,
 * the form field the message belongs to (nullable), and the retry time for {@code RATE_LIMITED}
 * (nullable). The message is fixed text and never contains the password or the email.
 */
public class AuthFailureException extends RuntimeException {

    private final ChatErrorCode code;
    private final String field;
    private final Integer retryAfterSeconds;

    public AuthFailureException(ChatErrorCode code) {
        this(code, null, null);
    }

    public AuthFailureException(ChatErrorCode code, String field) {
        this(code, field, null);
    }

    public AuthFailureException(ChatErrorCode code, String field, Integer retryAfterSeconds) {
        this(code, field, retryAfterSeconds, code.userMessage());
    }

    private AuthFailureException(ChatErrorCode code, String field, Integer retryAfterSeconds, String message) {
        super(message);
        this.code = code;
        this.field = field;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    /** For a failure whose text differs from the shared enum text, such as "Enter a valid email address." */
    public static AuthFailureException withMessage(ChatErrorCode code, String field, String message) {
        return new AuthFailureException(code, field, null, message);
    }

    public ChatErrorCode code() {
        return code;
    }

    public String field() {
        return field;
    }

    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
