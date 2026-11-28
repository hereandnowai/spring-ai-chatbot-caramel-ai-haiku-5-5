package ai.caramel.support.auth;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * The password rules (Constitution VI, 002 research A-4). A password is 12 to 128 code points after
 * NFKC normalization, and it must not be on the bundled common-password list (compared
 * case-insensitively). There are no composition rules.
 *
 * <p>The messages are fixed and carry no password text. Callers map the failure to
 * {@code WEAK_PASSWORD}.
 */
@Component
public class PasswordPolicy {

    static final int MIN_CODE_POINTS = 12;
    static final int MAX_CODE_POINTS = 128;

    private static final String COMMON_PASSWORDS = "auth/common-passwords.txt";

    private final Set<String> common;

    public PasswordPolicy() {
        this.common = loadCommonPasswords();
    }

    /** NFKC normalization, applied before hashing and before checking, so the same text matches on every system. */
    public String normalize(String raw) {
        return Normalizer.normalize(raw, Normalizer.Form.NFKC);
    }

    /**
     * @throws IllegalArgumentException with a fixed message when the password breaks the policy
     */
    public void check(String raw) {
        String normalized = normalize(raw);
        int length = normalized.codePointCount(0, normalized.length());
        if (length < MIN_CODE_POINTS || length > MAX_CODE_POINTS) {
            throw new IllegalArgumentException("Password length must be 12 to 128 characters.");
        }
        if (common.contains(normalized.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Password is too common.");
        }
    }

    private static Set<String> loadCommonPasswords() {
        Set<String> entries = new HashSet<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource(COMMON_PASSWORDS).getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String entry = line.trim();
                if (!entry.isEmpty() && !entry.startsWith("#")) {
                    entries.add(entry.toLowerCase(Locale.ROOT));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the common-password list", e);
        }
        return Set.copyOf(entries);
    }
}
