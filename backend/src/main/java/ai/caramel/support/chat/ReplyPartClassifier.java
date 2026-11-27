package ai.caramel.support.chat;

import java.util.List;
import org.springframework.ai.chat.model.Generation;

/**
 * Turns the model's reply parts into {@link ChatEvent}s (research R-9). One implementation handles
 * native thought parts; a tags implementation is reserved for {@code support.reply.thinking.mode=tags}.
 *
 * <p>Each reply gets its own {@link ReplySession}, so a session can hold state across parts (the
 * tags path needs this to hold a partial tag between chunks).
 */
public interface ReplyPartClassifier {

    /** Fresh state for one reply. */
    ReplySession newSession();

    /** The per-reply state machine. Parts are fed in arrival order. */
    interface ReplySession {

        /** Events for one part. Empty text yields no events. */
        List<ChatEvent> accept(Generation part);

        /** Events held back at the normal end of the reply. */
        List<ChatEvent> finish();
    }
}
