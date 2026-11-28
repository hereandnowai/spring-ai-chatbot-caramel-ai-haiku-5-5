package ai.caramel.support.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.caramel.support.MutableClock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

/** 002 User Story 4: the first user to claim a conversation ID owns it (data-model.md). */
class ConversationRegistryOwnerTest {

    private static final String USER_A = "user-a";
    private static final String USER_B = "user-b";

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-28T10:00:00Z"));
    private final ConversationRegistry registry = new ConversationRegistry(clock);

    @Test
    void theFirstClaimOwnsTheConversationAndTheOwnerCanClaimAgain() {
        String id = UUID.randomUUID().toString();

        registry.claim(USER_A, id);
        registry.claim(USER_A, id);

        assertThat(registry.ownerOf(id)).contains(USER_A);
    }

    @Test
    void aDifferentUserIsRefusedWithNotFound() {
        String id = UUID.randomUUID().toString();
        registry.claim(USER_A, id);

        assertThatThrownBy(() -> registry.claim(USER_B, id))
                .isInstanceOf(ConversationNotFoundException.class);
        assertThat(registry.ownerOf(id)).contains(USER_A);
    }

    @Test
    void fiftyConcurrentFirstClaimsOnANewIdYieldExactlyOneOwner() throws Exception {
        String id = UUID.randomUUID().toString();
        ExecutorService pool = Executors.newFixedThreadPool(50);
        try {
            List<Callable<Boolean>> claims = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                String user = "user-" + i;
                claims.add(() -> {
                    try {
                        registry.claim(user, id);
                        return true;
                    } catch (ConversationNotFoundException refused) {
                        return false;
                    }
                });
            }
            int successes = 0;
            for (Future<Boolean> result : pool.invokeAll(claims)) {
                if (result.get()) {
                    successes++;
                }
            }
            assertThat(successes).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(registry.ownerOf(id)).isPresent();
    }

    @Test
    void ownerOfAnUnknownIdIsEmpty() {
        assertThat(registry.ownerOf(UUID.randomUUID().toString())).isEmpty();
    }
}
