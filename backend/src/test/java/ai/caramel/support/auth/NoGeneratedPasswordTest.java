package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;

import ai.caramel.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * 002 research A-15 and Constitution II: Spring Boot must not create a default user with a
 * generated password and print it to the log. {@code AuthUserDetailsService} replaces that user.
 *
 * <p>The extra property gives this class its own cached context, so the startup log line is
 * written while this test's output capture is active. Without it, a context shared with an earlier
 * test would start before the capture and the assertion could pass without checking anything. The
 * {@code Started} check proves the capture really received the startup output.
 */
@SpringBootTest(properties = {
        "spring.ai.google.genai.api-key=test-key-not-real",
        "support.test-context=no-generated-password"
})
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class NoGeneratedPasswordTest {

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void startupDoesNotLogAGeneratedPassword(CapturedOutput output) {
        assertThat(output.getAll()).contains("Started ");
        assertThat(output.getAll()).doesNotContain("Using generated security password");
    }
}
