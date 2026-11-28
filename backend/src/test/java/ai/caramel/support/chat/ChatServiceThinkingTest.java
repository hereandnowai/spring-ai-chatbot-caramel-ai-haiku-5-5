package ai.caramel.support.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.caramel.support.TestSettings;
import ai.caramel.support.config.SupportProperties;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.test.StepVerifier;

/**
 * Reasoning ("thinking") handling in {@link ChatService} with a stub model (research R-7, R-8;
 * spec FR-021, FR-032, FR-033; contracts/sse-thinking-event.md section 6). Uses no network and no
 * key. Thought text must never reach the answer, the stream's answer text, or memory.
 */
class ChatServiceThinkingTest {
    /** The signed-in user every call in this test belongs to (002 research A-10). */
    private static final String USER_A = "11111111-1111-1111-1111-111111111111";


    private static final String CONVERSATION = "22222222-2222-4222-8222-222222222222";
    private static final String THOUGHT = "The customer gets 429 after a burst.";
    private static final String ANSWER = "A 429 means you hit a rate limit.";

    private ChatModel chatModel;
    private ChatMemory memory;
    private ChatService service;

    @BeforeEach
    void setUp() {
        chatModel = mock(ChatModel.class);
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        memory = MessageWindowChatMemory.builder().maxMessages(40).build();
        service = serviceWith(TestSettings.defaults());
    }

    @Test
    void thoughtThenAnswerInOneResponse() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(response(thought(THOUGHT), answer(ANSWER))));

        StepVerifier.create(service.stream(USER_A, CONVERSATION, "why 429?"))
                .expectNext(new ChatEvent.Thinking(THOUGHT))
                .expectNext(new ChatEvent.Token(ANSWER))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();
    }

    @Test
    void thoughtThenAnswerInSeparateResponses() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(response(thought(THOUGHT)), response(answer(ANSWER))));

        StepVerifier.create(service.stream(USER_A, CONVERSATION, "why 429?"))
                .expectNext(new ChatEvent.Thinking(THOUGHT))
                .expectNext(new ChatEvent.Token(ANSWER))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();
    }

    @Test
    void memoryHoldsOnlyUserAndAnswerAfterDone() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(response(thought(THOUGHT), answer(ANSWER))));

        StepVerifier.create(service.stream(USER_A, CONVERSATION, "why 429?"))
                .thenConsumeWhile(event -> !(event instanceof ChatEvent.Done))
                .assertNext(event -> {
                    assertThat(event).isInstanceOf(ChatEvent.Done.class);
                    // The memory write happens before Done is emitted (research R-8).
                    List<Message> stored = memory.get(ChatService.memoryKeyFor(USER_A, CONVERSATION));
                    assertThat(stored).hasSize(2);
                    assertThat(stored.get(0)).isInstanceOf(UserMessage.class);
                    assertThat(stored.get(0).getText()).isEqualTo("why 429?");
                    assertThat(stored.get(1)).isInstanceOf(AssistantMessage.class);
                    assertThat(stored.get(1).getText()).isEqualTo(ANSWER);
                    assertThat(stored.get(1).getText()).doesNotContain("customer gets 429");
                })
                .verifyComplete();
    }

    @Test
    void secondTurnPromptHasNoThoughtText() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(response(thought(THOUGHT), answer(ANSWER))),
                Flux.just(response(answer("Check the per-minute limit first."))));

        service.stream(USER_A, CONVERSATION, "why 429?").blockLast();
        service.stream(USER_A, CONVERSATION, "and how do I fix it?").blockLast();

        ArgumentCaptor<Prompt> prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, times(2)).stream(prompts.capture());
        List<String> sentOnSecondTurn = prompts.getAllValues().get(1).getInstructions().stream()
                .map(Message::getText)
                .toList();

        assertThat(sentOnSecondTurn).contains("why 429?", ANSWER, "and how do I fix it?");
        assertThat(sentOnSecondTurn).noneMatch(text -> text.contains("customer gets 429"));
    }

    /**
     * Research R-7: the first-activity timer covers the first model part of any kind, thought or
     * answer. A thought part at 0 ms and an answer at 500 ms must not time out under a 200 ms
     * first-activity limit. The empty-thought case matters too: a part with no visible text yields
     * no event, so only a timer on raw parts sees it as activity. A timer on the merged events
     * would fire here.
     */
    @Test
    void firstActivityTimerResetsOnThought() {
        service = serviceWith(TestSettings.withReplyLimits(Duration.ofMillis(200), Duration.ofSeconds(5)));

        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(response(thought(THOUGHT)))
                        .concatWith(Mono.delay(Duration.ofMillis(500))
                                .then(Mono.just(response(answer(ANSWER))))));

        StepVerifier.create(service.stream(USER_A, CONVERSATION, "why 429?"))
                .expectNext(new ChatEvent.Thinking(THOUGHT))
                .expectNext(new ChatEvent.Token(ANSWER))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();

        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(response(thought("")))
                        .concatWith(Mono.delay(Duration.ofMillis(500))
                                .then(Mono.just(response(answer(ANSWER))))));

        StepVerifier.create(service.stream(USER_A, CONVERSATION, "again"))
                .expectNext(new ChatEvent.Token(ANSWER))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();
    }

    @Test
    void thinkingDisabledSendsNoThinkingEvent() {
        service = serviceWith(TestSettings.thinkingDisabled());
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(response(thought(THOUGHT), answer(ANSWER))));

        StepVerifier.create(service.stream(USER_A, CONVERSATION, "why 429?"))
                .expectNext(new ChatEvent.Token(ANSWER))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();

        List<Message> stored = memory.get(ChatService.memoryKeyFor(USER_A, CONVERSATION));
        assertThat(stored).hasSize(2);
        assertThat(stored.get(1).getText()).isEqualTo(ANSWER);
    }

    @Test
    void thinkingDisabledRequestsNoThoughts() {
        // The real model reports Google options as its defaults; the merged request options keep
        // that type. A generic default would drop the Google-specific includeThoughts field.
        when(chatModel.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        service = serviceWith(TestSettings.thinkingDisabled());
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(response(answer(ANSWER))));

        StepVerifier.create(service.stream(USER_A, CONVERSATION, "why 429?"))
                .expectNext(new ChatEvent.Token(ANSWER))
                .expectNext(new ChatEvent.Done())
                .verifyComplete();

        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).stream(prompt.capture());
        GoogleGenAiChatOptions options = (GoogleGenAiChatOptions) prompt.getValue().getOptions();
        assertThat(options.getIncludeThoughts()).isFalse();
    }

    /**
     * Spec FR-014 and FR-017: a provider error after reasoning ends the reply as Failed and writes
     * nothing to memory, so a retry cannot duplicate the question.
     */
    @Test
    void failureAfterThinkingLeavesMemoryUnchanged() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.concat(
                        Flux.just(response(thought(THOUGHT))),
                        Flux.error(new IOException("dropped"))));

        StepVerifier.create(service.stream(USER_A, CONVERSATION, "why 429?"))
                .expectNext(new ChatEvent.Thinking(THOUGHT))
                .assertNext(event -> {
                    assertThat(event).isInstanceOf(ChatEvent.Failed.class);
                    assertThat(((ChatEvent.Failed) event).failure().code())
                            .isEqualTo(ChatErrorCode.PROVIDER_UNAVAILABLE);
                })
                .verifyComplete();

        assertThat(memory.get(ChatService.memoryKeyFor(USER_A, CONVERSATION))).isEmpty();
    }

    /**
     * FR-047 and research R-10: a reply that contains reasoning but no answer text is a failure,
     * never a successful Done. The client cannot detect this, so the server must.
     */
    @Test
    void thinkingOnlyReplyFailsWithInternalError() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(response(thought(THOUGHT))));

        StepVerifier.create(service.stream(USER_A, CONVERSATION, "why 429?"))
                .expectNext(new ChatEvent.Thinking(THOUGHT))
                .assertNext(event -> {
                    assertThat(event).isInstanceOf(ChatEvent.Failed.class);
                    assertThat(((ChatEvent.Failed) event).failure().code())
                            .isEqualTo(ChatErrorCode.INTERNAL_ERROR);
                })
                .verifyComplete();

        assertThat(memory.get(ChatService.memoryKeyFor(USER_A, CONVERSATION))).isEmpty();
    }

    /**
     * New chat (spec FR-013) cancels the reply. A cancel during reasoning writes no memory and
     * emits nothing after the cancel.
     */
    @Test
    void cancelWhileThinkingWritesNoMemory() {
        Sinks.Many<ChatResponse> model = Sinks.many().unicast().onBackpressureBuffer();
        when(chatModel.stream(any(Prompt.class))).thenReturn(model.asFlux());

        StepVerifier.create(service.stream(USER_A, CONVERSATION, "why 429?"))
                .then(() -> model.tryEmitNext(response(thought(THOUGHT))))
                .expectNext(new ChatEvent.Thinking(THOUGHT))
                .thenCancel()
                .verify();

        model.tryEmitNext(response(answer(ANSWER)));
        assertThat(memory.get(ChatService.memoryKeyFor(USER_A, CONVERSATION))).isEmpty();
    }

    private ChatService serviceWith(SupportProperties settings) {
        ChatClient client = ChatClient.builder(chatModel).build();
        return new ChatService(client, memory, new ChatErrorMapper(),
                new ConversationRegistry(Clock.systemUTC()), settings,
                new NativeReplyPartClassifier(settings.reply().thinking().enabled()));
    }

    private static ChatResponse response(Generation... parts) {
        return new ChatResponse(List.of(parts));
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
}
