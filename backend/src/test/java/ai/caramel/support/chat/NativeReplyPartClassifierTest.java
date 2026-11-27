package ai.caramel.support.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.Generation;

/**
 * Native routing of reply parts (research R-1, R-9). A part whose metadata {@code isThought} is
 * true is reasoning; any other part is answer text.
 */
class NativeReplyPartClassifierTest {

    @Test
    void thoughtPartBecomesThinking() {
        ReplyPartClassifier.ReplySession session = new NativeReplyPartClassifier(true).newSession();

        List<ChatEvent> events = session.accept(thought("I should check the rate limit."));

        assertThat(events).containsExactly(new ChatEvent.Thinking("I should check the rate limit."));
    }

    @Test
    void answerPartBecomesToken() {
        ReplyPartClassifier.ReplySession session = new NativeReplyPartClassifier(true).newSession();

        List<ChatEvent> events = session.accept(answer("Slow down and retry."));

        assertThat(events).containsExactly(new ChatEvent.Token("Slow down and retry."));
    }

    @Test
    void emptyTextGivesNoEvent() {
        ReplyPartClassifier.ReplySession session = new NativeReplyPartClassifier(true).newSession();

        assertThat(session.accept(answer(""))).isEmpty();
    }

    @Test
    void finishGivesNoEvents() {
        ReplyPartClassifier.ReplySession session = new NativeReplyPartClassifier(true).newSession();
        session.accept(answer("done"));

        assertThat(session.finish()).isEmpty();
    }

    @Test
    void disabledDropsThoughtParts() {
        ReplyPartClassifier.ReplySession session = new NativeReplyPartClassifier(false).newSession();

        assertThat(session.accept(thought("I should check the rate limit."))).isEmpty();
        assertThat(session.accept(answer("Slow down and retry."))).containsExactly(
                new ChatEvent.Token("Slow down and retry."));
    }

    @Test
    void blankThinkingIsDropped() {
        ReplyPartClassifier.ReplySession session = new NativeReplyPartClassifier(true).newSession();

        assertThat(session.accept(thought("   \n"))).isEmpty();
    }

    private static Generation thought(String text) {
        return new Generation(AssistantMessage.builder()
                .content(text)
                .properties(Map.of("isThought", true))
                .build());
    }

    private static Generation answer(String text) {
        return new Generation(new AssistantMessage(text));
    }
}
