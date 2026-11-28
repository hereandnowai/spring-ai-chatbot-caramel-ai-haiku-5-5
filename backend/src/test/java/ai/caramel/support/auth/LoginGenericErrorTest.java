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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Constitution VI and FR-008: a wrong password and an unknown email give the same answer, the same
 * status, the same code, the same message, and the same body. A body with no password is a
 * malformed request, not a credential failure.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class LoginGenericErrorTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";
    private static final String GENERIC_MESSAGE = "Email or password is incorrect.";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private AuthService authService;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void wrongPasswordForRegisteredEmailGivesTheGenericInvalidCredentials() throws Exception {
        String email = "wrong." + UUID.randomUUID() + "@example.com";
        authService.register(email, PASSWORD);

        mvc.perform(login(email, "not-the-right-password-000"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.message").value(GENERIC_MESSAGE))
                .andExpect(jsonPath("$.field").doesNotExist());
    }

    @Test
    void unknownEmailWithAnyPasswordGivesTheSameBodyAsAWrongPassword() throws Exception {
        String registered = "known." + UUID.randomUUID() + "@example.com";
        authService.register(registered, PASSWORD);
        String unknown = "unknown." + UUID.randomUUID() + "@example.com";

        MvcResult wrongPassword = mvc.perform(login(registered, "not-the-right-password-000"))
                .andExpect(status().isUnauthorized())
                .andReturn();
        MvcResult unknownEmail = mvc.perform(login(unknown, PASSWORD))
                .andExpect(status().isUnauthorized())
                .andReturn();
        MvcResult unknownEmailOtherPassword = mvc.perform(login(unknown, "x"))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(unknownEmail.getResponse().getContentAsString())
                .isEqualTo(wrongPassword.getResponse().getContentAsString());
        assertThat(unknownEmailOtherPassword.getResponse().getContentAsString())
                .isEqualTo(wrongPassword.getResponse().getContentAsString());
    }

    @Test
    void bodyWithNoPasswordIsInvalidRequestWithNoField() throws Exception {
        String body = "{\"email\":\"someone@example.com\"}";

        mvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.field").doesNotExist());
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder login(
            String email, String password) {
        return post("/api/auth/login")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
    }
}
