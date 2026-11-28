package ai.caramel.support.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import ai.caramel.support.MutableClock;
import ai.caramel.support.TestSettings;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.ChatMemory;

/**
 * Research R-16: conversations idle longer than the TTL are cleared; active ones are kept.
 * 002 User Story 4: the idle sweep clears the owner's memory under {@code <userId>:<conversationId>}
 * and releases the ownership binding.
 */
class ConversationExpiryTest {

    private static final String OWNER = "owner-user";

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-14T10:00:00Z"));
    private ConversationRegistry registry;
    private ChatMemory chatMemory;
    private ConversationExpiryTask task;

    @BeforeEach
    void setUp() {
        registry = new ConversationRegistry(clock);
        chatMemory = mock(ChatMemory.class);
        task = new ConversationExpiryTask(registry, chatMemory, clock, TestSettings.defaults());
    }

    @Test
    void idleConversationIsClearedUnderItsOwnersKeyAndTheBindingIsReleased() {
        registry.claim(OWNER, "idle");
        registry.tryBeginTurn("idle");
        registry.endTurn("idle");
        clock.advance(Duration.ofHours(3));

        task.expireIdleConversations();

        verify(chatMemory).clear(ChatService.memoryKeyFor(OWNER, "idle"));
        assertThat(registry.isTracked("idle")).isFalse();
        assertThat(registry.ownerOf("idle")).isEmpty();
    }

    @Test
    void aConversationWithATurnInFlightIsKept() {
        registry.claim(OWNER, "active");
        registry.tryBeginTurn("active"); // still streaming
        clock.advance(Duration.ofHours(3));

        task.expireIdleConversations();

        verify(chatMemory, never()).clear(ChatService.memoryKeyFor(OWNER, "active"));
        assertThat(registry.isTracked("active")).isTrue();
    }

    @Test
    void recentlyUsedConversationIsKept() {
        registry.claim(OWNER, "recent");
        registry.tryBeginTurn("recent");
        registry.endTurn("recent");
        clock.advance(Duration.ofHours(1));

        task.expireIdleConversations();

        verify(chatMemory, never()).clear(ChatService.memoryKeyFor(OWNER, "recent"));
        assertThat(registry.isTracked("recent")).isTrue();
    }
}
