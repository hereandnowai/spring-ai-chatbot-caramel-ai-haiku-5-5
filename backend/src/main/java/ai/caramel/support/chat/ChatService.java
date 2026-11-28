package ai.caramel.support.chat;

import ai.caramel.support.config.SupportProperties;
import java.util.List;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Service layer: runs one customer turn through the support {@link ChatClient} and returns the
 * reply as a stream of {@link ChatEvent}s. Nothing is sent to the model until the returned
 * {@link Flux} is subscribed.
 *
 * <p>Memory is owned here, not by a memory advisor. The turn is read from memory when it starts,
 * and the question and the answer text are written only after the reply completes normally
 * (research R-8). Thought text is never written (Constitution IV).
 */
@Service
public class ChatService {

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;
    private final ChatErrorMapper errorMapper;
    private final ConversationRegistry conversations;
    private final SupportProperties.Reply replyLimits;
    private final boolean thinkingEnabled;
    private final ReplyPartClassifier classifier;

    public ChatService(
            ChatClient chatClient,
            ChatMemory chatMemory,
            ChatErrorMapper errorMapper,
            ConversationRegistry conversations,
            SupportProperties properties,
            ReplyPartClassifier classifier) {
        this.chatClient = chatClient;
        this.chatMemory = chatMemory;
        this.errorMapper = errorMapper;
        this.conversations = conversations;
        this.replyLimits = properties.reply();
        this.thinkingEnabled = properties.reply().thinking().enabled();
        this.classifier = classifier;
    }

    /**
     * Streams the reply to one message in the given conversation. Memory is scoped to
     * {@code conversationId}.
     *
     * <p>{@code userId} is the authenticated user, read by the controller before the stream starts
     * (002 research A-14). It is accepted here and not used yet; conversation ownership uses it in a
     * later step.
     *
     * <p>A failed, timed-out, or cancelled turn writes nothing to memory, so a retry does not
     * duplicate the question (research R-8, R-11).
     *
     * @throws ConversationBusyException synchronously, before any streaming, if a turn is already
     *     in flight for this conversation. The controller maps this to HTTP 409.
     */
    public Flux<ChatEvent> stream(String userId, String conversationId, String message) {
        if (!conversations.tryBeginTurn(conversationId)) {
            throw new ConversationBusyException();
        }

        return Flux.defer(() -> reply(conversationId, message))
                .onErrorResume(error -> Flux.just(new ChatEvent.Failed(errorMapper.map(error))))
                .doOnSubscribe(subscription -> conversations.attachTurn(conversationId, subscription::cancel))
                // doOnTerminate and doOnCancel run before the terminal signal reaches the caller.
                // doFinally would run after it, so a caller that starts the next turn as soon as
                // the reply completes could still see the turn as in flight.
                .doOnTerminate(() -> conversations.endTurn(conversationId))
                .doOnCancel(() -> conversations.endTurn(conversationId));
    }

    /**
     * New chat: cancels any in-flight turn, forgets the conversation, and clears its memory.
     * Clearing an unknown id is a no-op.
     *
     * <p>Order matters. {@code remove} cancels the in-flight turn. A cancelled turn writes nothing,
     * so clearing memory after that leaves the conversation empty.
     */
    public void clear(String userId, String conversationId) {
        conversations.remove(conversationId);
        chatMemory.clear(conversationId);
    }

    /**
     * Expiry path for a conversation the idle sweep found. The sweep has no user ID yet, because
     * ownership is not recorded until a later step, so this clears by conversation ID only. That is
     * correct while memory is still keyed by conversation ID alone. Owner-aware expiry replaces this.
     */
    public void expire(String conversationId) {
        conversations.remove(conversationId);
        chatMemory.clear(conversationId);
    }

    /** One reply, subscribed per call. Builds fresh state for each subscription. */
    private Flux<ChatEvent> reply(String conversationId, String message) {
        List<Message> history = List.copyOf(chatMemory.get(conversationId));
        ReplyPartClassifier.ReplySession session = classifier.newSession();
        StringBuilder answer = new StringBuilder();

        Flux<ChatEvent> events = chatClient.prompt()
                .messages(history)
                .user(message)
                .options(GoogleGenAiChatOptions.builder().includeThoughts(thinkingEnabled))
                .stream()
                .chatResponse()
                // First-activity deadline (spec FR-015, research R-5, R-7). It covers the first model
                // part of any kind, thought or answer, before classification, so a part with no visible
                // text still counts as activity. Later parts have no per-item limit.
                .timeout(Mono.delay(replyLimits.firstTokenTimeout()), ignored -> Mono.never())
                .concatMapIterable(ChatResponse::getResults)
                .concatMapIterable(session::accept)
                .concatWith(Flux.defer(() -> Flux.fromIterable(session.finish())))
                .doOnNext(event -> {
                    if (event instanceof ChatEvent.Token token) {
                        answer.append(token.text());
                    }
                })
                // Overall deadline for the whole reply, including reasoning (spec FR-044).
                .takeUntilOther(Mono.delay(replyLimits.deadline())
                        .then(Mono.error(() -> new ChatFailureException(ChatErrorCode.TIMEOUT))));

        return events.concatWith(Flux.defer(() -> commitTurn(conversationId, message, answer)));
    }

    /**
     * Writes the completed turn to memory, then emits {@link ChatEvent.Done}. Only the question
     * and the answer text are stored. The write runs before Done, so the next turn always sees
     * this one in its history.
     *
     * <p>A reply with no answer text (reasoning only) is a failure, not a success: it ends as
     * {@code INTERNAL_ERROR} and writes nothing (spec FR-047, research R-10).
     */
    private Flux<ChatEvent> commitTurn(String conversationId, String message, StringBuilder answer) {
        if (answer.isEmpty()) {
            return Flux.just(new ChatEvent.Failed(ChatFailure.of(ChatErrorCode.INTERNAL_ERROR)));
        }
        chatMemory.add(conversationId, List.of(
                new UserMessage(message),
                new AssistantMessage(answer.toString())));
        return Flux.just(new ChatEvent.Done());
    }
}
