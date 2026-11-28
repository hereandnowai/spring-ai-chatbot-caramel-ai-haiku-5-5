package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * Constitution VI and 002 research A-4: 12 to 128 code points after NFKC normalization, a
 * case-insensitive common-password check, and no composition rules.
 */
class PasswordPolicyTest {

    private final PasswordPolicy policy = new PasswordPolicy();

    @Test
    void elevenCharactersIsRejected() {
        assertThatThrownBy(() -> policy.check("abcdefghijk"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void twelveAndOneHundredAndTwentyEightCharactersAreAccepted() {
        assertThatCode(() -> policy.check("kestrel-orbit"))
                .doesNotThrowAnyException();
        assertThatCode(() -> policy.check("x".repeat(128)))
                .doesNotThrowAnyException();
    }

    @Test
    void oneHundredAndTwentyNineCharactersIsRejected() {
        assertThatThrownBy(() -> policy.check("x".repeat(129)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void normalizeAppliesNfkc() {
        // U+FF41 (fullwidth a) becomes ASCII a under NFKC, so the stored text is the same on every system.
        assertThat(policy.normalize("ａbcdefghijkl")).isEqualTo("abcdefghijkl");
    }

    @Test
    void commonPasswordIsRejectedCaseInsensitively() {
        assertThatThrownBy(() -> policy.check("password1234"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy.check("PASSWORD1234"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void passphraseWithoutCompositionRulesIsAccepted() {
        assertThatCode(() -> policy.check("quiet-river-lantern"))
                .doesNotThrowAnyException();
    }
}
