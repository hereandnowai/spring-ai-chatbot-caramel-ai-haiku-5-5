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
 * 002 US1 acceptance: a visitor registers, gets {@code 201} with the trimmed, lower-case email and a
 * UUID, and leaves with a server-side session that holds the {@link AuthenticatedUser} principal.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RegisterSuccessTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void registerReturnsCreatedAndStartsASignedInSession() throws Exception {
        String local = "Ana." + UUID.randomUUID();
        String body = "{\"email\":\"  " + local + "@Example.com \",\"password\":\"" + PASSWORD + "\"}";

        MvcResult result = mvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(local.toLowerCase(Locale.ROOT) + "@example.com"))
                .andExpect(jsonPath("$.id").value(org.hamcrest.Matchers.matchesRegex(
                        "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")))
                .andReturn();

        HttpSession session = result.getRequest().getSession(false);
        assertThat(session).as("a session is created at sign-up").isNotNull();
        SecurityContext context = (SecurityContext) session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertThat(context).isNotNull();
        assertThat(context.getAuthentication().getPrincipal()).isInstanceOf(AuthenticatedUser.class);
    }
}
