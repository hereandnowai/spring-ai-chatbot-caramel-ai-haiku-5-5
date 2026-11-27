package ai.caramel.support.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/**
 * Binding of the {@code support.reply.thinking.*} settings (spec FR-023, research R-9). Binds the
 * real property keys with {@link Binder}, so the record defaults are the ones the app uses.
 */
class SupportPropertiesThinkingTest {

    @Test
    void thinkingEnabledDefaultsToTrue() {
        SupportProperties props = bind(Map.of());

        assertThat(props.reply().thinking().enabled()).isTrue();
    }

    @Test
    void thinkingModeDefaultsToNative() {
        SupportProperties props = bind(Map.of());

        assertThat(props.reply().thinking().mode())
                .isEqualTo(SupportProperties.Reply.Thinking.Mode.NATIVE);
    }

    @Test
    void thinkingModeTagsBindsToTags() {
        SupportProperties props = bind(Map.of("support.reply.thinking.mode", "tags"));

        assertThat(props.reply().thinking().mode())
                .isEqualTo(SupportProperties.Reply.Thinking.Mode.TAGS);
    }

    /** Binds the existing reply deadlines plus the given overrides under {@code support}. */
    private static SupportProperties bind(Map<String, String> overrides) {
        Map<String, String> values = new java.util.HashMap<>(Map.of(
                "support.reply.first-token-timeout", "30s",
                "support.reply.deadline", "60s"));
        values.putAll(overrides);
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("support", SupportProperties.class)
                .get();
    }
}
