package ai.caramel.support.auth;

import ai.caramel.support.chat.ChatErrorCode;
import java.time.Clock;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Sign-up rules (002 plan, Constitution VI). The controller calls this and never touches the
 * repository or the encoder. Failures are {@link AuthFailureException}s with fixed messages.
 *
 * <p>Passwords are NFKC-normalized, checked by {@link PasswordPolicy}, and hashed only through the
 * {@link PasswordEncoder} bean. The raw password is never stored, logged, or returned.
 */
@Service
public class AuthService {

    /** Shape check only: one "@", a dot in the domain, no spaces (FR-002). Deliberately not RFC 5322. */
    private static final Pattern EMAIL_SHAPE = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final int MAX_EMAIL_LENGTH = 254;
    private static final String INVALID_EMAIL_MESSAGE = "Enter a valid email address.";

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final Clock clock;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder,
                       PasswordPolicy passwordPolicy, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.clock = clock;
    }

    public AuthenticatedUser register(String email, String password) {
        // The email is checked before the password, so the first error the customer sees is the first field.
        String normalizedEmail = (email == null ? "" : email).trim().toLowerCase(Locale.ROOT);
        validateEmail(normalizedEmail);
        String normalizedPassword = passwordPolicy.normalize(password == null ? "" : password);
        try {
            passwordPolicy.check(normalizedPassword);
        } catch (IllegalArgumentException e) {
            throw new AuthFailureException(ChatErrorCode.WEAK_PASSWORD, "password");
        }
        UserRepository.UserAccount account;
        try {
            account = users.insert(normalizedEmail, passwordEncoder.encode(normalizedPassword));
        } catch (DuplicateKeyException e) {
            // The unique index on lower(email) is the last guard against two sign-ups racing for one address.
            throw new AuthFailureException(ChatErrorCode.EMAIL_UNAVAILABLE, "email");
        }
        return new AuthenticatedUser(account.id(), account.email());
    }

    /** The message is the one for the sign-up form, not the chat composer text for INVALID_REQUEST. */
    private static void validateEmail(String normalizedEmail) {
        if (normalizedEmail.isEmpty()
                || normalizedEmail.length() > MAX_EMAIL_LENGTH
                || !EMAIL_SHAPE.matcher(normalizedEmail).matches()) {
            throw AuthFailureException.withMessage(ChatErrorCode.INVALID_REQUEST, "email", INVALID_EMAIL_MESSAGE);
        }
    }
}
