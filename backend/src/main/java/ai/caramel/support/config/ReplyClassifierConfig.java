package ai.caramel.support.config;

import ai.caramel.support.chat.NativeReplyPartClassifier;
import ai.caramel.support.chat.ReplyPartClassifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Picks the reply-part classifier from {@code support.reply.thinking.mode} (research R-9).
 *
 * <p>{@code native} is built. {@code tags} is reserved: it fails at startup, so the property can
 * never silently do nothing. A tags classifier is added only if a later spike shows native fails.
 */
@Configuration(proxyBeanMethods = false)
class ReplyClassifierConfig {

    @Bean
    ReplyPartClassifier replyPartClassifier(SupportProperties properties) {
        SupportProperties.Reply.Thinking thinking = properties.reply().thinking();
        return switch (thinking.mode()) {
            case NATIVE -> new NativeReplyPartClassifier(thinking.enabled());
            case TAGS -> throw new IllegalStateException(
                    "support.reply.thinking.mode=tags is not implemented (research R-9)");
        };
    }
}
