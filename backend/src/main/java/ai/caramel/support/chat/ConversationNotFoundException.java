package ai.caramel.support.chat;

/**
 * The conversation is unknown, or it belongs to another user. Both cases get the same answer, so
 * ownership cannot be probed (002 contracts/chat-api-auth-changes.md). The web layer maps this to
 * HTTP 404 with {@code CONVERSATION_NOT_FOUND}, never 403.
 */
public class ConversationNotFoundException extends RuntimeException {

    public ConversationNotFoundException() {
        super("Conversation not found for this user");
    }
}
