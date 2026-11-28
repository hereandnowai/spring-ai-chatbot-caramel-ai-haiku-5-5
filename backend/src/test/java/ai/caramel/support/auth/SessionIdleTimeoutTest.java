package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;

import ai.caramel.support.TestcontainersConfiguration;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 002 US3 and Constitution VI: a session ends after 8 hours of inactivity. The container enforces the
 * idle limit, so this checks the configured value it reads, not the timer itself.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@Import(TestcontainersConfiguration.class)
class SessionIdleTimeoutTest {

    @Autowired
    private ServerProperties serverProperties;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void idleSessionTimeoutIsEightHours() {
        assertThat(serverProperties.getServlet().getSession().getTimeout())
                .isEqualTo(Duration.ofHours(8));
    }
}
