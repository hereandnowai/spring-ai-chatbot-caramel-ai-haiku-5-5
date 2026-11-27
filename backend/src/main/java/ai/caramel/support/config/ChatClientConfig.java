package ai.caramel.support.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

/**
 * The single support {@link ChatClient}: persona and guardrails from the system prompt file. Memory
 * is owned by {@code ChatService}, not by a memory advisor, so thought text can never be written
 * to it (research R-8). Persona changes belong in {@code prompts/support-system.st}, never in the
 * UI (Constitution III).
 */
@Configuration(proxyBeanMethods = false)
class ChatClientConfig {

    @Bean
    ChatClient supportChatClient(
            ChatClient.Builder builder,
            @Value("classpath:prompts/support-system.st") Resource systemPrompt) {
        return builder
                .defaultSystem(systemPrompt)
                .build();
    }
}
