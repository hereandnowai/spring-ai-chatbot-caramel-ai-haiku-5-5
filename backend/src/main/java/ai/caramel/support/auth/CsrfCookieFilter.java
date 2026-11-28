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
        CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        if (csrfToken != null) {
            // Reading the token is what makes Spring save it and write the cookie. The value is never logged.
            csrfToken.getToken();
        }
        filterChain.doFilter(request, response);
    }
}
