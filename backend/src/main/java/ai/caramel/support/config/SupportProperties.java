package ai.caramel.support.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Service-level settings for the support chat. Defaults match spec.md and research.md; they can
 * be overridden in application.properties.
 */
@Validated
@ConfigurationProperties("support")
public record SupportProperties(
        @Valid @DefaultValue Provider provider,
        @Valid @DefaultValue Reply reply,
        @Valid @DefaultValue Memory memory,
        @Valid @DefaultValue RateLimit rateLimit) {

    /** HTTP-level timeout applied to each call to the model provider (research R-4). */
    public record Provider(@NotNull @DefaultValue("55s") Duration timeout) {}

    /** Deadlines for one streamed reply (spec FR-015, research R-5), and the thinking settings. */
    public record Reply(
            @NotNull @DefaultValue("30s") Duration firstTokenTimeout,
            @NotNull @DefaultValue("60s") Duration deadline,
            @Valid @DefaultValue Thinking thinking) {

        /**
         * Reasoning ("thinking") settings (spec FR-023, research R-1, R-6, R-9). {@code enabled}
         * false drops reasoning on the server; {@code mode} selects how reasoning is recognised.
         */
        public record Thinking(@DefaultValue("true") boolean enabled, @DefaultValue("NATIVE") Mode mode) {

            /** NATIVE: the model returns thought parts. TAGS: reserved, not implemented (R-9). */
            public enum Mode { NATIVE, TAGS }
        }
    }

    /** Conversation memory bounds (research R-10, R-16). */
    public record Memory(
            @Min(2) @Max(200) @DefaultValue("40") int maxMessages,
            @NotNull @DefaultValue("2h") Duration idleTtl) {}

    /** Per-client message limit (spec FR-016, research R-8). */
    public record RateLimit(
            @Min(1) @Max(1000) @DefaultValue("20") int perMinute,
            @DefaultValue("false") boolean trustForwardedFor) {}
}
