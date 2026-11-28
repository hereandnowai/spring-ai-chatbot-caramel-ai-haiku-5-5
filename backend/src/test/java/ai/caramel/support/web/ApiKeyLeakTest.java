package ai.caramel.support.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestcontainersConfiguration;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import reactor.core.publisher.Flux;

/**
 * Constitution II and spec FR-018, FR-019, SC-007: the provider key must not appear in any response
 * or log line, including error responses and a provider error whose text contains the key.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=" + ApiKeyLeakTest.CANARY)
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@Import(TestcontainersConfiguration.class)
class ApiKeyLeakTest {

    static final String CANARY = "CANARY-KEY-do-not-leak-98765";

    /** The signed-in user for every request, so the chat and clear calls reach the code under test. */
    private static final UUID USER_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void keyNeverAppearsInAnyResponseOrLog(CapturedOutput output) throws Exception {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        // A provider error that echoes the key in its message.
        when(chatModel.stream(any(Prompt.class)))
                .thenReturn(Flux.error(new IOException("authentication failed for key " + CANARY)));

        String conversation = UUID.randomUUID().toString();
        List<String> seen = new ArrayList<>();
        seen.add(record(mvc.perform(turn(conversation, "a question")).andReturn()));
        seen.add(record(mvc.perform(post("/api/chat")
                        .with(signedIn())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json")).andReturn()));
        seen.add(record(mvc.perform(delete("/api/chat/not-a-uuid").with(signedIn())).andReturn()));
        seen.add(record(mvc.perform(delete("/api/chat/" + conversation).with(signedIn())).andReturn()));
        for (int i = 0; i < 25; i++) {
            seen.add(record(mvc.perform(turn(conversation, "burst " + i)).andReturn()));
        }

        assertThat(seen).allSatisfy(response -> assertThat(response).doesNotContain(CANARY));
        assertThat(output.getAll()).doesNotContain(CANARY);
    }

    /**
     * Thinking replies (spec FR-021, constitution II): a reply that reasons and then fails with a
     * provider error echoing the key, and a reply that reasons and then answers. Neither response
     * nor log may contain the key.
     */
    @Test
    void keyNeverAppearsInThinkingResponseOrLog(CapturedOutput output) throws Exception {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.stream(any(Prompt.class)))
                .thenReturn(Flux.concat(
                        Flux.just(new ChatResponse(List.of(thought("Checking the rate limit first.")))),
                        Flux.error(new IOException("authentication failed for key " + CANARY))))
                .thenReturn(Flux.just(new ChatResponse(List.of(
                        thought("Reasoning about the 429 burst."),
                        answer("A 429 means you hit a rate limit.")))));

        // Own client address: the rate limiter counts per address, and the test above uses 127.0.0.1.
        String conversation = UUID.randomUUID().toString();
        List<String> seen = new ArrayList<>();
        seen.add(record(mvc.perform(turn(conversation, "a question").with(from("203.0.113.10"))).andReturn()));
        seen.add(record(mvc.perform(turn(conversation, "a follow-up").with(from("203.0.113.10"))).andReturn()));

        // The two replies must take the intended paths, so the key checks are not vacuous.
        assertThat(seen.get(0)).contains("event:thinking").contains("event:error");
        assertThat(seen.get(1)).contains("event:thinking").contains("event:token").contains("event:done");
        assertThat(seen).allSatisfy(response -> assertThat(response).doesNotContain(CANARY));
        assertThat(output.getAll()).doesNotContain(CANARY);
    }

    private static Generation thought(String text) {
        return new Generation(AssistantMessage.builder()
                .content(text)
                .properties(Map.of("isThought", true))
                .build());
    }

    private static Generation answer(String text) {
        return new Generation(new AssistantMessage(text));
    }

    /** Status, headers, and body of one response, as one string, after any async dispatch. */
    private String record(MvcResult result) throws Exception {
        if (result.getRequest().isAsyncStarted()) {
            result = mvc.perform(asyncDispatch(result)).andReturn();
        }
        StringBuilder text = new StringBuilder();
        text.append(result.getResponse().getStatus()).append('\n');
        for (String name : result.getResponse().getHeaderNames()) {
            text.append(name).append(": ").append(result.getResponse().getHeaderValues(name)).append('\n');
        }
        text.append(result.getResponse().getContentAsString());
        return text.toString();
    }

    private static RequestPostProcessor from(String remoteAddress) {
        return request -> {
            request.setRemoteAddr(remoteAddress);
            return request;
        };
    }

    private static MockHttpServletRequestBuilder turn(String conversation, String message) {
        return post("/api/chat")
                .with(signedIn())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .content("{\"conversationId\":\"" + conversation + "\",\"message\":\"" + message + "\"}");
    }

    private static RequestPostProcessor signedIn() {
        return AuthTestSupport.signedIn(USER_ID, "user@example.com");
    }
}
