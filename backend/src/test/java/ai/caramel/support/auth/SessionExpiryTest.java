package ai.caramel.support.auth;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.MutableClock;
import ai.caramel.support.TestcontainersConfiguration;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 002 US3 and FR-011: a session ends 7 days after sign-in, even while it stays active. The test moves
 * the injected {@link Clock} forward (the same clock the absolute-limit filter reads), so the check
 * does not wait for real time.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SessionExpiryTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";

    /** The clock every component in this context reads. The test advances it explicitly. */
    private static final MutableClock CLOCK = new MutableClock(Instant.parse("2026-11-01T00:00:00Z"));

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    /** Replaces the production clock for this context only. */
    @TestConfiguration(proxyBeanMethods = false)
    static class MovableClockConfig {

        /** Named differently from the production {@code clock} bean, so the two definitions do not clash. */
        @Bean
        @Primary
        Clock movableClock() {
            return CLOCK;
        }
    }

    @Test
    void sessionEndsSevenDaysAfterSignInEvenWhileActive() throws Exception {
        MockHttpSession session = registerAndGetSession();

        CLOCK.advance(Duration.ofDays(6).plusHours(23));
        mvc.perform(get("/api/auth/me").session(session).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        CLOCK.advance(Duration.ofHours(1).plusSeconds(1));
        mvc.perform(get("/api/auth/me").session(session).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private MockHttpSession registerAndGetSession() throws Exception {
        String email = "expiry." + UUID.randomUUID() + "@example.com";
        MvcResult registered = mvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return (MockHttpSession) registered.getRequest().getSession(false);
    }
}
