package ai.caramel.support.web;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import ai.caramel.support.TestcontainersConfiguration;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import reactor.core.publisher.Flux;

/**
 * Checks over a real HTTP port that tokens are flushed as the model produces them (spec SC-001,
 * research R-9). The model is stubbed to emit one chunk every 400 ms. If the stack buffered the
 * reply, every event would arrive together at the end, and the gap between the first token and
 * the done event would be near zero.
 *
 * <p>Each test signs up through the real endpoints first, because {@code POST /api/chat} needs a
 * session and a CSRF header (002 contracts). The model is mocked, so no network or real key is used.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.ai.google.genai.api-key=test-key-not-real")
@Import(TestcontainersConfiguration.class)
class StreamingFlushTest {

    private static final String CONVERSATION = "11111111-1111-4111-8111-111111111111";
    private static final String PASSWORD = "correct-horse-battery-staple-42";

    @LocalServerPort
    private int port;

    @MockitoBean
    private ChatModel chatModel;

    /** The cookie header and CSRF header that a signed-in browser would send. */
    private record Session(String cookieHeader, String csrfToken) {
    }

    @BeforeEach
    void stubSlowModel() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.interval(Duration.ofMillis(400)).take(3).map(i -> chunk("tok" + i)));
    }

    @Test
    void tokensArriveWhileTheReplyIsStillBeingGenerated() throws Exception {
        Map<String, Long> firstSeenAtMillis = readEventTimes(signUp());

        long firstToken = firstSeenAtMillis.get("token");
        long done = firstSeenAtMillis.get("done");

        assertThat(done - firstToken)
                .as("gap between first token and done, in ms (buffered output would be ~0)")
                .isGreaterThan(500);
    }

    /**
     * Visits {@code GET /api/auth/me} for the {@code XSRF-TOKEN} cookie, then registers a new account
     * with that token. Registration rotates the CSRF token, so the newest value from the response is kept.
     */
    private Session signUp() throws Exception {
        HttpURLConnection me = open("GET", "/api/auth/me");
        String visitorToken = cookieValue(me, "XSRF-TOKEN");
        me.getResponseCode();
        me.disconnect();
        assertThat(visitorToken).as("a visitor receives the XSRF-TOKEN cookie").isNotNull();

        String email = "streaming." + UUID.randomUUID() + "@example.com";
        HttpURLConnection register = open("POST", "/api/auth/register");
        register.setDoOutput(true);
        register.setRequestProperty("Cookie", "XSRF-TOKEN=" + visitorToken);
        register.setRequestProperty("X-XSRF-TOKEN", visitorToken);
        register.setRequestProperty("Content-Type", "application/json");
        String body = "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}";
        try (OutputStream out = register.getOutputStream()) {
            out.write(body.getBytes(UTF_8));
        }
        int status = register.getResponseCode();
        String sessionId = cookieValue(register, "JSESSIONID");
        String rotatedToken = cookieValue(register, "XSRF-TOKEN");
        register.disconnect();

        assertThat(status).as("register succeeds").isEqualTo(201);
        assertThat(sessionId).as("register sets the session cookie").isNotNull();
        String csrf = rotatedToken != null ? rotatedToken : visitorToken;
        return new Session("JSESSIONID=" + sessionId + "; XSRF-TOKEN=" + csrf, csrf);
    }

    /** Returns, for each SSE event name, the time in ms at which its first line arrived. */
    private Map<String, Long> readEventTimes(Session session) throws Exception {
        HttpURLConnection connection = open("POST", "/api/chat");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("Accept", "text/event-stream");
        connection.setRequestProperty("Cookie", session.cookieHeader());
        connection.setRequestProperty("X-XSRF-TOKEN", session.csrfToken());
        String body = "{\"conversationId\":\"" + CONVERSATION + "\",\"message\":\"hi\"}";
        try (OutputStream out = connection.getOutputStream()) {
            out.write(body.getBytes(UTF_8));
        }

        Map<String, Long> seen = new HashMap<>();
        long start = System.nanoTime();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(connection.getInputStream(), UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("event:")) {
                    String name = line.substring("event:".length()).trim();
                    long elapsed = (System.nanoTime() - start) / 1_000_000L;
                    seen.putIfAbsent(name, elapsed);
                }
            }
        } finally {
            connection.disconnect();
        }
        assertThat(seen).containsKeys("token", "done");
        return seen;
    }

    private HttpURLConnection open(String method, String path) throws Exception {
        HttpURLConnection connection = (HttpURLConnection)
                URI.create("http://localhost:" + port + path).toURL().openConnection();
        connection.setRequestMethod(method);
        return connection;
    }

    /**
     * The value of a named cookie from the response's {@code Set-Cookie} headers, or null. When a
     * name is set twice, the last value wins, as in a browser. Sign-in first expires the old
     * {@code XSRF-TOKEN} (an empty value) and then sets the rotated one.
     */
    private static String cookieValue(HttpURLConnection connection, String name) {
        List<String> setCookies = connection.getHeaderFields().get("Set-Cookie");
        if (setCookies == null) {
            return null;
        }
        String value = null;
        for (String header : setCookies) {
            String pair = header.split(";", 2)[0];
            if (pair.startsWith(name + "=") && pair.length() > name.length() + 1) {
                value = pair.substring(name.length() + 1);
            }
        }
        return value;
    }

    private static ChatResponse chunk(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}
