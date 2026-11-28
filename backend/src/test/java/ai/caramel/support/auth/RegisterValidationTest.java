package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.TestcontainersConfiguration;
import java.util.Locale;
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
 * 002 FR-001 to FR-004 and FR-030: sign-up rejects a malformed email or a weak password with a
 * field-specific {@code 400}, and a rejected sign-up never creates a row.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RegisterValidationTest {

    private static final String WEAK_PASSWORD_MESSAGE =
            "Choose a password of 12 to 128 characters that isn't a common password.";
    private static final String STRONG_PASSWORD = "correct-horse-battery-staple-42";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void malformedEmailIsRejectedNamingTheEmailField() throws Exception {
        mvc.perform(register("not-an-email", STRONG_PASSWORD))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.field").value("email"))
                .andExpect(jsonPath("$.message").value("Enter a valid email address."));
        assertNoRowFor("not-an-email");
    }

    @Test
    void emailLongerThan254CharactersIsRejectedNamingTheEmailField() throws Exception {
        String tooLong = "a".repeat(245) + "@example.com";
        assertThat(tooLong.length()).isGreaterThan(254);

        mvc.perform(register(tooLong, STRONG_PASSWORD))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.field").value("email"));
        assertNoRowFor(tooLong);
    }

    @Test
    void elevenCharacterPasswordIsWeakAndNamesThePasswordField() throws Exception {
        String email = freshEmail();

        mvc.perform(register(email, "abcdefghijk"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"))
                .andExpect(jsonPath("$.field").value("password"));
        assertNoRowFor(email);
    }

    @Test
    void oneHundredTwentyNineCharacterPasswordIsWeakWithTheFixedMessage() throws Exception {
        String email = freshEmail();

        mvc.perform(register(email, "x".repeat(129)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"))
                .andExpect(jsonPath("$.field").value("password"))
                .andExpect(jsonPath("$.message").value(WEAK_PASSWORD_MESSAGE));
        assertNoRowFor(email);
    }

    @Test
    void commonPasswordIsWeakRegardlessOfCase() throws Exception {
        String email = freshEmail();

        mvc.perform(register(email, "Password1234"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
        assertNoRowFor(email);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder register(
            String email, String password) {
        String body = "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
        return post("/api/auth/register")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static String freshEmail() {
        return "validation." + UUID.randomUUID() + "@example.com";
    }

    private void assertNoRowFor(String email) {
        Long count = jdbc.sql("select count(*) from users where lower(email) = :email")
                .param("email", email.trim().toLowerCase(Locale.ROOT))
                .query(Long.class)
                .single();
        assertThat(count).as("no account is created for a rejected sign-up").isZero();
    }
}
