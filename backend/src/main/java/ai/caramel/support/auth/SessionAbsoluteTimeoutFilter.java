package ai.caramel.support.auth;

import ai.caramel.support.config.AuthProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Ends a session {@link AuthProperties#absoluteSessionLimit()} after sign-in, however active it is
 * (FR-011, Constitution VI, 002 research A-7). The servlet container enforces only the idle limit,
 * so this filter reads the {@code signedInAt} attribute that {@code AuthController} stores at sign-in.
 *
 * <p>When the limit has passed, the session is invalidated and the security context is cleared. The
 * context was already loaded from the session earlier in the chain, so clearing it here is what makes
 * the request fail the authorization check with {@code 401 UNAUTHENTICATED}.
 *
 * <p>Not a {@code @Component}: {@link SecurityConfig} creates it and adds it to the chain.
 */
public class SessionAbsoluteTimeoutFilter extends OncePerRequestFilter {

    /** The session attribute that holds the sign-in time as an {@link Instant}. */
    static final String SIGNED_IN_AT = "signedInAt";

    private final AuthProperties properties;
    private final Clock clock;

    public SessionAbsoluteTimeoutFilter(AuthProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(SIGNED_IN_AT) instanceof Instant signedInAt
                && clock.instant().isAfter(signedInAt.plus(properties.absoluteSessionLimit()))) {
            session.invalidate();
            SecurityContextHolder.clearContext();
        }
        filterChain.doFilter(request, response);
    }
}
