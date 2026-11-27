package ai.caramel.support.config;

import static org.assertj.core.api.Assertions.assertThat;

import ai.caramel.support.chat.NativeReplyPartClassifier;
import ai.caramel.support.chat.ReplyPartClassifier;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * Selection of the reply-part classifier by {@code support.reply.thinking.mode} (research R-9).
 * Native is built. Tags is reserved, so it must fail at startup, not do nothing silently.
 */
class ReplyClassifierConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ReplyClassifierConfig.class);

    @Test
    void nativeModeBuildsNativeClassifier() {
        runner.withBean(SupportProperties.class,
                        () -> settingsWithMode(SupportProperties.Reply.Thinking.Mode.NATIVE))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ReplyPartClassifier.class);
                    assertThat(context.getBean(ReplyPartClassifier.class))
                            .isInstanceOf(NativeReplyPartClassifier.class);
                });
    }

    @Test
    void tagsModeFailsAtStartupWithClearMessage() {
        runner.withBean(SupportProperties.class,
                        () -> settingsWithMode(SupportProperties.Reply.Thinking.Mode.TAGS))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("not implemented");
                });
    }

    private static SupportProperties settingsWithMode(SupportProperties.Reply.Thinking.Mode mode) {
        return new SupportProperties(
                new SupportProperties.Provider(Duration.ofSeconds(55)),
                new SupportProperties.Reply(
                        Duration.ofSeconds(30),
                        Duration.ofSeconds(60),
                        new SupportProperties.Reply.Thinking(true, mode)),
                new SupportProperties.Memory(40, Duration.ofHours(2)),
                new SupportProperties.RateLimit(20, false));
    }
}
