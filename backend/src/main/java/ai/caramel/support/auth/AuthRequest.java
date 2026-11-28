package ai.caramel.support.auth;

/**
 * The body of {@code POST /api/auth/register} and {@code POST /api/auth/login} (002 contracts). There
 * are no validation annotations: {@link AuthService} applies the rules, so the messages can name the
 * field (FR-030). Never log this record, because it holds the password.
 */
public record AuthRequest(String email, String password) {
}
