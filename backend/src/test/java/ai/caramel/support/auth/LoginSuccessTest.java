package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.TestcontainersConfiguration;
import jakarta.servlet.http.HttpSession;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 002 US2 acceptance: a returning user signs in with mixed-case email. The response is {@code 200}
 * with the lower-case email, and the server-side session holds the {@link AuthenticatedUser}
 * principal.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class LoginSuccessTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AuthService authService;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void loginWithMixedCaseEmailStartsASignedInSession() throws Exception {
        String local = "Login." + UUID.randomUUID();
        String lowerEmail = (local + "@Example.com").toLowerCase(Locale.ROOT);
        authService.register(lowerEmail, PASSWORD);

        String body = "{\"email\":\"  " + local.toUpperCase(Locale.ROOT) + "@EXAMPLE.com \",\"password\":\""
                + PASSWORD + "\"}";

        MvcResult result = mvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(lowerEmail))
                .andExpect(jsonPath("$.id").exists())
                .andReturn();

        HttpSession session = result.getRequest().getSession(false);
        assertThat(session).as("a session is created at sign-in").isNotNull();
        SecurityContext context = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(context).isNotNull();
        assertThat(context.getAuthentication().getPrincipal()).isInstanceOf(AuthenticatedUser.class);
    }
}
