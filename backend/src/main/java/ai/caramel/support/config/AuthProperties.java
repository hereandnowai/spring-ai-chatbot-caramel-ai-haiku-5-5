package ai.caramel.support.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Account and session settings (002 plan, Constitution VI). The idle limit is not here: it is
 * {@code server.servlet.session.timeout}, which the servlet container enforces.
 */
@Validated
@ConfigurationProperties("support.auth")
public record AuthProperties(
        /** Longest a session lasts after sign-in, however active it is (FR-011, research A-7). */
        @NotNull @DefaultValue("7d") Duration absoluteSessionLimit) {
}
