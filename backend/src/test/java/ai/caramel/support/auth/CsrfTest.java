package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestcontainersConfiguration;
import jakarta.servlet.http.Cookie;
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
 * 002 research A-5 and the chat contract: state-changing calls need an {@code X-XSRF-TOKEN} header
 * that matches the {@code XSRF-TOKEN} cookie. A missing or wrong token is {@code 403 CSRF_INVALID},
 * checked before authorization. An unauthenticated visitor still receives the cookie.
 *
 * <p>Isolation: MockMvc's {@code csrf()} post-processor replaces the repository on the shared
 * {@code CsrfFilter} of a cached context, and other classes that call {@code csrf()} would leave that
 * change behind. The extra property below gives this class a context of its own, so the cookie
 * behavior under test is the real one whatever the test order. It does not use
 * {@code @DirtiesContext}, which would stop the shared PostgreSQL container for later classes.
 */
@SpringBootTest(properties = {
        "spring.ai.google.genai.api-key=test-key-not-real",
        "spring.application.name=caramel-csrf-test"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CsrfTest {

    private static final String CONVERSATION = "11111111-1111-4111-8111-111111111111";
    private static final String CHAT_BODY = "{\"conversationId\":\"" + CONVERSATION + "\",\"message\":\"hi\"}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void postChatWithoutCsrfHeaderIsForbiddenAsCsrfInvalid() throws Exception {
        mvc.perform(post("/api/chat")
                        .with(AuthTestSupport.signedInWithoutCsrf(UUID.randomUUID(), "csrf.missing@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CHAT_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    @Test
    void postChatWithWrongCsrfHeaderIsForbiddenAsCsrfInvalid() throws Exception {
        mvc.perform(post("/api/chat")
                        .with(AuthTestSupport.signedInWithoutCsrf(UUID.randomUUID(), "csrf.wrong@example.com"))
                        .header("X-XSRF-TOKEN", "not-the-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CHAT_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    @Test
    void visitorWithoutSessionStillReceivesTheXsrfCookie() throws Exception {
        mvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(cookie().exists("XSRF-TOKEN"));
    }

    @Test
    void cookieValueEchoedInXsrfHeaderIsAcceptedNotForbidden() throws Exception {
        MvcResult first = mvc.perform(get("/api/auth/me")).andReturn();
        Cookie xsrf = first.getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrf).isNotNull();

        mvc.perform(delete("/api/chat/" + CONVERSATION)
                        .with(AuthTestSupport.signedInWithoutCsrf(UUID.randomUUID(), "csrf.echo@example.com"))
                        .cookie(xsrf)
                        .header("X-XSRF-TOKEN", xsrf.getValue()))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotEqualTo(403));
    }
}
