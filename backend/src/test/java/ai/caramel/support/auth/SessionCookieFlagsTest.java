package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;

import ai.caramel.support.TestcontainersConfiguration;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.RestClient;

/**
 * Constitution VI and 002 research A-8: the session cookie is {@code HttpOnly}, {@code Secure}, and
 * {@code SameSite=Lax} by default. Runs on a real port so the {@code Set-Cookie} header is the one a
 * browser would receive. Only the cookie's attributes are asserted and printed, never its value.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = "spring.ai.google.genai.api-key=test-key-not-real")
@Import(TestcontainersConfiguration.class)
class SessionCookieFlagsTest {

    private static final String PASSWORD = "correct-horse-battery-staple-42";
    private static final String SESSION_COOKIE = "JSESSIONID";
    private static final String CSRF_COOKIE = "XSRF-TOKEN";

    @LocalServerPort
    private int port;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void sessionCookieIsHttpOnlySecureAndSameSiteLax() throws IOException {
        RestClient client = RestClient.create("http://localhost:" + port);

        // A visitor's first call sets the XSRF-TOKEN cookie (002 contracts).
        List<String> visitorCookies = client.get()
                .uri("/api/auth/me")
                .exchange((request, response) -> setCookies(response));
        String csrf = cookieValue(visitorCookies, CSRF_COOKIE);

        String email = "cookie." + UUID.randomUUID() + "@example.com";
        String body = "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}";

        List<String> registerCookies = client.post()
                .uri("/api/auth/register")
                .header("X-XSRF-TOKEN", csrf)
                .header(HttpHeaders.COOKIE, CSRF_COOKIE + "=" + csrf)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange((request, response) -> setCookies(response));

        String sessionCookie = setCookieNamed(registerCookies, SESSION_COOKIE);
        String attributes = sessionCookie.substring(sessionCookie.indexOf(';') + 1).toLowerCase(Locale.ROOT);
        assertThat(attributes)
                .as("JSESSIONID attributes (value not shown)")
                .contains("httponly", "secure", "samesite=lax");
    }

    /** Every {@code Set-Cookie} header, as the server sent it. */
    private static List<String> setCookies(ClientHttpResponse response) throws IOException {
        List<String> values = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        return values == null ? List.of() : values;
    }

    private static String setCookieNamed(List<String> setCookies, String name) {
        return setCookies.stream()
                .filter(cookie -> cookie.startsWith(name + "="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No " + name + " Set-Cookie header was sent"));
    }

    /** The value of a named cookie, without its attributes. */
    private static String cookieValue(List<String> setCookies, String name) {
        String cookie = setCookieNamed(setCookies, name);
        int end = cookie.indexOf(';');
        return cookie.substring(name.length() + 1, end < 0 ? cookie.length() : end);
    }
}
