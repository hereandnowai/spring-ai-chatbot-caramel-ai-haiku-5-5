package ai.caramel.support.chat;

import ai.caramel.support.config.SupportProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Clears conversations that have been idle longer than {@code support.memory.idle-ttl} (research
 * R-16). Without this, a public endpoint could grow memory without bound. Nothing is persisted, so
 * an expired conversation is simply gone.
 *
 * <p>Memory is keyed by owner and conversation (002 A-10), so each idle conversation is cleared
 * under its owner's key, and its ownership binding is released.
 */
@Component
public class ConversationExpiryTask {

    private final ConversationRegistry conversations;
    private final ChatMemory chatMemory;
    private final Clock clock;
    private final Duration idleTtl;

    public ConversationExpiryTask(
            ConversationRegistry conversations,
            ChatMemory chatMemory,
            Clock clock,
            SupportProperties properties) {
        this.conversations = conversations;
        this.chatMemory = chatMemory;
        this.clock = clock;
        this.idleTtl = properties.memory().idleTtl();
    }

    @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT5M")
    public void expireIdleConversations() {
        Instant cutoff = clock.instant().minus(idleTtl);
        for (ConversationRegistry.OwnedConversation idle : conversations.idleBefore(cutoff)) {
            conversations.remove(idle.conversationId());
            chatMemory.clear(ChatService.memoryKeyFor(idle.userId(), idle.conversationId()));
        }
    }
}
