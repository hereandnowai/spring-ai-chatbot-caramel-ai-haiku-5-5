package ai.caramel.support.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The {@code thinking} event carries reasoning text only (contracts/sse-thinking-event.md). */
class ChatEventThinkingTest {

    @Test
    void thinkingEventCarriesItsText() {
        assertThat(new ChatEvent.Thinking("abc").text()).isEqualTo("abc");
    }

    @Test
    void thinkingIsAChatEvent() {
        ChatEvent event = new ChatEvent.Thinking("abc");

        assertThat(event).isInstanceOf(ChatEvent.class);
    }
}
