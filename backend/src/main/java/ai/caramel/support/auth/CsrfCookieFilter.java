package ai.caramel.support.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Makes sure the {@code XSRF-TOKEN} cookie is set on every response, including the {@code 401} for a
 * visitor with no session (002 research A-5). Spring Security saves a deferred CSRF token only when
 * the token is read, and a single-page app needs the cookie before its first sign-in.
 *
 * <p>Not a {@code @Component}: {@link SecurityConfig} adds it to the chain, so it runs once.
 */
public class CsrfCookieFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        writeCookie(request);
        filterChain.doFilter(request, response);
    }

    /**
     * Writes the {@code XSRF-TOKEN} cookie for the token that is current for this request. Sign-in
     * rotates the token, and Spring's rotation is deferred: it clears the old cookie and creates the
     * new token only when something reads it. {@code AuthController} calls this after sign-in, so the
     * browser gets the new token in the same response (002 research A-5). The value is never logged.
     */
    static void writeCookie(HttpServletRequest request) {
        CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (csrfToken != null) {
            csrfToken.getToken();
        }
    }
}
