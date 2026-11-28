package ai.caramel.support.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestSettings;
import ai.caramel.support.auth.JsonSecurityHandlers;
import ai.caramel.support.auth.PasswordEncoderConfig;
import ai.caramel.support.auth.SecurityConfig;
import ai.caramel.support.config.AuthProperties;
import ai.caramel.support.config.SupportProperties;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * An {@link AccessDeniedException} raised by a controller for a signed-in user must reach the
 * security handler and become a {@code 403} JSON body. If the catch-all exception handler takes it,
 * the client would see a {@code 500}, which hides the security decision.
 */
@WebMvcTest(controllers = SecurityExceptionPassThroughTest.Probe.class)
@Import({
        SecurityConfig.class,
        PasswordEncoderConfig.class,
        JsonSecurityHandlers.class,
        GlobalExceptionHandler.class,
        SecurityExceptionPassThroughTest.Probe.class
})
class SecurityExceptionPassThroughTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @Test
    void accessDeniedFromASignedInRequestIsA403JsonNotA500() throws Exception {
        mvc.perform(get("/probe/deny")
                        .with(AuthTestSupport.signedIn(UUID.randomUUID(), "probe.user@example.com")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    /**
     * {@code @WebMvcTest} creates the servlet filters, so {@link RateLimitFilter} is built here and
     * needs its settings and clock.
     */
    @TestConfiguration
    static class FilterDependencies {

        @Bean
        SupportProperties supportProperties() {
            return TestSettings.defaults();
        }

        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }

        /** {@link SecurityConfig} builds the absolute-session filter from these settings (002 A-7). */
        @Bean
        AuthProperties authProperties() {
            return new AuthProperties(Duration.ofDays(7));
        }
    }

    @RestController
    static class Probe {

        @GetMapping("/probe/deny")
        void deny() {
            throw new AccessDeniedException("probe denied");
        }
    }
}
