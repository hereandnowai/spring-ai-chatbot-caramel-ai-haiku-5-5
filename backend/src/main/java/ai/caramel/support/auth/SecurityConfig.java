package ai.caramel.support.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

/**
 * The one security filter chain (002 research A-5, A-6). Registration and sign-in are public. Every
 * other request needs a session. Unauthenticated requests and CSRF failures get JSON from
 * {@link JsonSecurityHandlers}, never a redirect or a login page. Form login and HTTP Basic are not
 * enabled.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
public class SecurityConfig {

    /** The contract sends the token in {@code X-XSRF-TOKEN} (002 contracts/chat-api-auth-changes.md). */
    static final String CSRF_HEADER = "X-XSRF-TOKEN";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JsonSecurityHandlers jsonHandlers) throws Exception {
        CookieCsrfTokenRepository csrfRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepository.setHeaderName(CSRF_HEADER);

        http
                .csrf(csrf -> csrf
                        .spa()
                        .csrfTokenRepository(csrfRepository))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/register", "/api/auth/login", "/error").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(jsonHandlers)
                        .accessDeniedHandler(jsonHandlers))
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class);

        return http.build();
    }
}
