package ai.caramel.support.auth;

import ai.caramel.support.config.AuthProperties;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;

/**
 * The one security filter chain (002 research A-5, A-6). Registration and sign-in are public. Every
 * other request needs a session. Unauthenticated requests and CSRF failures get JSON from
 * {@link JsonSecurityHandlers}, never a redirect or a login page. Form login and HTTP Basic are not
 * enabled.
 *
 * <p>The session pieces that sign-in needs are beans: the {@link SecurityContextRepository} that
 * saves the context into the session, and the {@link SessionAuthenticationStrategy} that changes the
 * session ID and rotates the CSRF token. {@code AuthController} calls the strategy explicitly, because
 * JSON sign-in does not use a login filter. The filter chain uses the same two beans.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
public class SecurityConfig {

    /** The contract sends the token in {@code X-XSRF-TOKEN} (002 contracts/chat-api-auth-changes.md). */
    static final String CSRF_HEADER = "X-XSRF-TOKEN";

    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setHeaderName(CSRF_HEADER);
        return repository;
    }

    /**
     * Checks a sign-in against the stored hash. {@link DaoAuthenticationProvider} gives the same
     * {@code BadCredentialsException} for an unknown email and a wrong password, and runs a dummy hash
     * for an unknown email, so the response time does not reveal which emails are registered (FR-008).
     */
    @Bean
    AuthenticationManager authenticationManager(UserDetailsService userDetailsService,
                                                PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /**
     * Same steps Spring Security applies by default after a sign-in: change the session ID (session
     * fixation), then rotate the CSRF token. The order matters: the session ID changes first.
     */
    @Bean
    SessionAuthenticationStrategy sessionAuthenticationStrategy(CsrfTokenRepository csrfTokenRepository) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(),
                new CsrfAuthenticationStrategy(csrfTokenRepository)));
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JsonSecurityHandlers jsonHandlers,
                                            CsrfTokenRepository csrfTokenRepository,
                                            SecurityContextRepository securityContextRepository,
                                            SessionAuthenticationStrategy sessionAuthenticationStrategy,
                                            AuthProperties authProperties,
                                            Clock clock)
            throws Exception {
        http
                .csrf(csrf -> csrf
                        .spa()
                        .csrfTokenRepository(csrfTokenRepository))
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                .sessionManagement(session -> session
                        .sessionAuthenticationStrategy(sessionAuthenticationStrategy))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/register", "/api/auth/login", "/error").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(jsonHandlers)
                        .accessDeniedHandler(jsonHandlers))
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID")
                        // 204 whether or not a session existed, so sign-out is idempotent (002 contracts).
                        .logoutSuccessHandler((request, response, authentication) ->
                                response.setStatus(HttpServletResponse.SC_NO_CONTENT)))
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                // After the context is loaded from the session, so an expired session can be cleared (FR-011).
                .addFilterAfter(new SessionAbsoluteTimeoutFilter(authProperties, clock),
                        SecurityContextHolderFilter.class);

        return http.build();
    }
}
