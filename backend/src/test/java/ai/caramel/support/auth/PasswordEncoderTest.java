package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 002 research A-3: passwords are hashed with Argon2id through the delegating encoder, so the
 * stored value carries the {@code {argon2}} prefix and the 128-character limit is honored.
 * The 250 ms timing target is checked by hand in quickstart step 12; this test only guards
 * against a grossly slow configuration.
 */
class PasswordEncoderTest {

    private final PasswordEncoder encoder = new PasswordEncoderConfig().passwordEncoder();

    @Test
    void longPasswordIsHashedWithArgon2AndMatches() {
        String password = "a".repeat(127) + "Z";

        long startNanos = System.nanoTime();
        String hash = encoder.encode(password);
        long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000;
        System.out.println("PasswordEncoderTest: one argon2 encode took " + elapsedMillis + " ms");

        assertThat(hash).startsWith("{argon2}");
        assertThat(encoder.matches(password, hash)).isTrue();
        assertThat(elapsedMillis).isLessThan(2000);
    }

    @Test
    void passwordThatDiffersInLastCharacterDoesNotMatch() {
        String hash = encoder.encode("a".repeat(127) + "Z");

        assertThat(encoder.matches("a".repeat(127) + "Y", hash)).isFalse();
    }
}
