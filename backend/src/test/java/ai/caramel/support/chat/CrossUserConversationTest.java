package ai.caramel.support.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.AuthTestSupport;
import ai.caramel.support.TestcontainersConfiguration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.ai.chat.messages.Message;
import reactor.core.publisher.Flux;

/**
 * 002 User Story 4 and Constitution VI: a conversation belongs to the user who first used its ID.
 * Another user's send or delete gets 404 CONVERSATION_NOT_FOUND, never 403, and the model is not
 * called for them. The 404 is the same for an unknown ID, so ownership cannot be probed.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CrossUserConversationTest {

    private static final UUID USER_A = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    private static final UUID USER_B = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");
    private static final String A_QUESTION = "a-private-question-about-invoices";
    private static final String A_ANSWER = "answer-to-a-private-question";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void anotherUsersConversationCannotBeContinuedReadOrDeleted() throws Exception {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage(A_ANSWER))))));
        String conversation = UUID.randomUUID().toString();

        // (1) User A starts the conversation and the reply completes.
        MvcResult started = mvc.perform(post("/api/chat")
                        .with(AuthTestSupport.signedIn(USER_A, "a@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(turn(conversation, A_QUESTION)))
                .andExpect(request().asyncStarted())
                .andReturn();
        mvc.perform(asyncDispatch(started)).andExpect(status().isOk());
        verify(chatModel, times(1)).stream(any(Prompt.class));

        // (2) and (3) User B continues the conversation. The reply is a plain 404 with no content.
        mvc.perform(post("/api/chat")
                        .with(AuthTestSupport.signedIn(USER_B, "b@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(turn(conversation, "b-question")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CONVERSATION_NOT_FOUND"))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString(A_ANSWER))))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("event:token"))));
        verify(chatModel, times(1)).stream(any(Prompt.class));

        // (4) User B cannot delete it. User A's conversation is untouched and keeps its memory.
        mvc.perform(delete("/api/chat/" + conversation)
                        .with(AuthTestSupport.signedIn(USER_B, "b@example.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CONVERSATION_NOT_FOUND"));

        MvcResult followUp = mvc.perform(post("/api/chat")
                        .with(AuthTestSupport.signedIn(USER_A, "a@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(turn(conversation, "a-follow-up")))
                .andExpect(request().asyncStarted())
                .andReturn();
        mvc.perform(asyncDispatch(followUp)).andExpect(status().isOk());

        ArgumentCaptor<Prompt> prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(2)).stream(prompts.capture());
        List<String> sentToModel = prompts.getValue().getInstructions().stream()
                .map(Message::getText)
                .toList();
        assertThat(sentToModel).anyMatch(text -> text.contains(A_QUESTION));

        // (5) An unused identifier is also 404 for user B, so ownership cannot be probed.
        mvc.perform(delete("/api/chat/" + UUID.randomUUID())
                        .with(AuthTestSupport.signedIn(USER_B, "b@example.com")))
                .andExpect(status().isNotFound());
    }

    private static String turn(String conversation, String message) {
        return "{\"conversationId\":\"" + conversation + "\",\"message\":\"" + message + "\"}";
    }
}
