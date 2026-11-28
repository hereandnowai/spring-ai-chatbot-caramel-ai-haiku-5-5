package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 002 FR-006: a second sign-up for an address that differs only in case or spacing is refused with a
 * neutral message. It does not say that the address is registered. The users table keeps one row.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RegisterDuplicateEmailTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";
    private static final String NEUTRAL_MESSAGE =
            "This email address can't be used. Sign in, or contact support if you need help with your password.";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void secondSignUpThatDiffersOnlyInCaseAndSpacingIsRefusedWithNeutralMessage() throws Exception {
        String local = "Ana." + UUID.randomUUID();
        String first = local + "@example.com";
        String second = "  " + local.toUpperCase() + "@EXAMPLE.com ";

        mvc.perform(register(first)).andExpect(status().isCreated());

        mvc.perform(register(second))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_UNAVAILABLE"))
                .andExpect(jsonPath("$.field").value("email"))
                .andExpect(jsonPath("$.message").value(NEUTRAL_MESSAGE));

        Long rows = jdbc.sql("select count(*) from users where lower(email) = :email")
                .param("email", first.toLowerCase(java.util.Locale.ROOT))
                .query(Long.class)
                .single();
        assertThat(rows).as("the address has exactly one account").isEqualTo(1L);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder register(String email) {
        String body = "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}";
        return post("/api/auth/register")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }
}
