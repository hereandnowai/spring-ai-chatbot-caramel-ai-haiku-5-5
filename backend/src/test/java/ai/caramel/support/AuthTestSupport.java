package ai.caramel.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

import ai.caramel.support.auth.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Signs a MockMvc request in as a given user, without going through sign-in. Tests of security
 * behavior (401, 403, cookie flags) use the real sign-in and CSRF flow instead of this helper.
 */
public final class AuthTestSupport {

    private AuthTestSupport() {
    }

    /** Signed in, and with a valid CSRF token, so the request passes both checks. */
    public static RequestPostProcessor signedIn(UUID id, String email) {
        RequestPostProcessor auth = signedInWithoutCsrf(id, email);
        return request -> csrf().postProcessRequest(auth.postProcessRequest(request));
    }

    /** Signed in, with no CSRF token: the request reaches the CSRF check and fails it. */
    public static RequestPostProcessor signedInWithoutCsrf(UUID id, String email) {
        AuthenticatedUser principal = new AuthenticatedUser(id, email);
        UsernamePasswordAuthenticationToken token = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        return authentication(token);
    }
}
