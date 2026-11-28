package ai.caramel.support.web;

import static org.assertj.core.api.Assertions.assertThat;

import ai.caramel.support.chat.ChatErrorCode;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 002 contracts/chat-api-auth-changes.md: six new codes with fixed user messages, and an optional
 * {@code field} on {@link ApiError} that appears only when it is set.
 */
class AuthErrorCodeTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void newCodesHaveTheFixedMessagesFromTheContract() {
        assertThat(ChatErrorCode.UNAUTHENTICATED.userMessage())
                .isEqualTo("Your session has expired. Please sign in again.");
        assertThat(ChatErrorCode.CSRF_INVALID.userMessage())
                .isEqualTo("Something went wrong with your request. Please try again.");
        assertThat(ChatErrorCode.CONVERSATION_NOT_FOUND.userMessage())
                .isEqualTo("This conversation is no longer available. Please start a new chat.");
        assertThat(ChatErrorCode.INVALID_CREDENTIALS.userMessage())
                .isEqualTo("Email or password is incorrect.");
        assertThat(ChatErrorCode.EMAIL_UNAVAILABLE.userMessage())
                .isEqualTo("This email address can't be used. Sign in, or contact support if you need help with your password.");
        assertThat(ChatErrorCode.WEAK_PASSWORD.userMessage())
                .isEqualTo("Choose a password of 12 to 128 characters that isn't a common password.");
    }

    @Test
    void errorWithFieldSerializesTheFieldKey() {
        ApiError error = new ApiError(ChatErrorCode.INVALID_REQUEST, "Enter a valid email address.", null, "email");

        JsonNode json = objectMapper.valueToTree(error);

        assertThat(json.has("field")).isTrue();
        assertThat(json.get("field").asString()).isEqualTo("email");
    }

    @Test
    void errorWithoutFieldOmitsTheFieldKey() {
        JsonNode json = objectMapper.valueToTree(ApiError.of(ChatErrorCode.INTERNAL_ERROR));

        assertThat(json.has("field")).isFalse();
        assertThat(json.get("code").asString()).isEqualTo("INTERNAL_ERROR");
    }
}
