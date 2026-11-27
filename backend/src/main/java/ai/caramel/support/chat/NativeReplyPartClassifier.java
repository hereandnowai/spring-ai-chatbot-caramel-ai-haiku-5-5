package ai.caramel.support.chat;

import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.model.Generation;

/**
 * Routes native reply parts (research R-1, R-9). A part whose metadata {@code isThought} is true
 * becomes {@link ChatEvent.Thinking}; any other part becomes {@link ChatEvent.Token}. Empty text
 * gives no event. This class holds no state across parts, so {@link #newSession()} returns a
 * session that only forwards.
 *
 * <p>{@code thinkingEnabled} is stored here and applied in US2 (T055): when false, thought parts
 * are dropped before they reach the stream.
 */
public final class NativeReplyPartClassifier implements ReplyPartClassifier {

    /** Metadata key that Spring AI's Google GenAI model sets on thought parts (research R-5). */
    static final String IS_THOUGHT = "isThought";

    private final boolean thinkingEnabled;

    public NativeReplyPartClassifier(boolean thinkingEnabled) {
        this.thinkingEnabled = thinkingEnabled;
    }

    @Override
    public ReplySession newSession() {
        return new ReplySession() {
            @Override
            public List<ChatEvent> accept(Generation part) {
                String text = part.getOutput().getText();
                if (text == null || text.isEmpty()) {
                    return List.of();
                }
                if (isThought(part)) {
                    return List.of(new ChatEvent.Thinking(text));
                }
                return List.of(new ChatEvent.Token(text));
            }

            @Override
            public List<ChatEvent> finish() {
                return List.of();
            }
        };
    }

    private static boolean isThought(Generation part) {
        Map<String, Object> metadata = part.getOutput().getMetadata();
        return metadata != null && Boolean.TRUE.equals(metadata.get(IS_THOUGHT));
    }
}
