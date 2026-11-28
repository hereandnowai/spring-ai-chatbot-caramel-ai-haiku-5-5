package ai.caramel.support.chat;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;

/**
 * Per-conversation bookkeeping held in process memory (data-model.md, Conversation): the owning
 * user, last activity, whether a turn is in flight, and how to cancel that turn.
 *
 * <p>This does not store messages. Messages live in Spring AI chat memory. The registry only
 * decides whether a new turn may start and when a conversation is idle.
 */
@Component
public class ConversationRegistry {

    private final Clock clock;
    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    public ConversationRegistry(Clock clock) {
        this.clock = clock;
    }

    /**
     * Binds the conversation to {@code userId} (002 data-model.md, conversation ownership). The
     * first claim creates the binding, atomically through {@code computeIfAbsent}. A claim by any
     * other user throws {@link ConversationNotFoundException}, the same answer as an unknown ID.
     */
    public void claim(String userId, String conversationId) {
        Entry entry = entries.computeIfAbsent(conversationId, id -> new Entry(userId, clock.instant()));
        if (!entry.ownerUserId.equals(userId)) {
            throw new ConversationNotFoundException();
        }
    }

    /** The user who owns this conversation, if it is tracked. */
    public Optional<String> ownerOf(String conversationId) {
        Entry entry = entries.get(conversationId);
        return entry == null ? Optional.empty() : Optional.of(entry.ownerUserId);
    }

    /**
     * Marks a turn as in flight. Returns {@code false} if a turn is already in flight for this
     * conversation, in which case the caller must reject the request with CONVERSATION_BUSY.
     * The conversation must already be claimed; an unclaimed ID is refused as not found.
     */
    public boolean tryBeginTurn(String conversationId) {
        Entry entry = entries.get(conversationId);
        if (entry == null) {
            throw new ConversationNotFoundException();
        }
        if (!entry.inFlight.compareAndSet(false, true)) {
            return false;
        }
        entry.lastActivityAt = clock.instant();
        return true;
    }

    /** Clears the in-flight flag when a turn completes, fails, or is cancelled. */
    public void endTurn(String conversationId) {
        Entry entry = entries.get(conversationId);
        if (entry != null) {
            entry.turn = null;
            entry.lastActivityAt = clock.instant();
            entry.inFlight.set(false);
        }
    }

    /** Records the cancel handle for the in-flight turn, so New chat can stop it. */
    public void attachTurn(String conversationId, Disposable turn) {
        Entry entry = entries.get(conversationId);
        if (entry != null) {
            entry.turn = turn;
        }
    }

    /** Cancels any in-flight turn and forgets the conversation. */
    public void remove(String conversationId) {
        Entry entry = entries.remove(conversationId);
        if (entry != null && entry.turn != null) {
            entry.turn.dispose();
        }
    }

    /**
     * Conversations with no turn in flight whose last activity is before the cutoff, each with its
     * owner. The owner is needed to find the memory key (002 A-10).
     */
    public List<OwnedConversation> idleBefore(Instant cutoff) {
        List<OwnedConversation> idle = new ArrayList<>();
        entries.forEach((id, entry) -> {
            if (!entry.inFlight.get() && entry.lastActivityAt.isBefore(cutoff)) {
                idle.add(new OwnedConversation(entry.ownerUserId, id));
            }
        });
        return idle;
    }

    /** A tracked conversation and the user who owns it. */
    public record OwnedConversation(String userId, String conversationId) {
    }

    /** Whether any conversation is tracked under this id. Used by tests and cleanup. */
    public boolean isTracked(String conversationId) {
        return entries.containsKey(conversationId);
    }

    private static final class Entry {
        final String ownerUserId;
        final AtomicBoolean inFlight = new AtomicBoolean(false);
        volatile Instant lastActivityAt;
        volatile Disposable turn;

        Entry(String ownerUserId, Instant createdAt) {
            this.ownerUserId = ownerUserId;
            this.lastActivityAt = createdAt;
        }
    }
}
