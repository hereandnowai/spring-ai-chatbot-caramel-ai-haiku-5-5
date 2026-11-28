package ai.caramel.support.auth;

import ai.caramel.support.web.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ai.caramel.support.chat.ChatErrorCode;

/**
 * Account endpoints under {@code /api/auth} (002 contracts/auth-api.openapi.yaml). Register and
 * sign-in are public. A successful register starts a server-side session, carried by the
 * {@code HttpOnly} cookie. The response body is only {@code {id, email}}. Never a password, never a
 * session identifier.
 *
 * <p>The {@link Clock} is injected so the absolute session limit (002 research A-7) can read
 * {@code signedInAt} from the same clock the tests control.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final SecurityContextRepository securityContextRepository;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final Clock clock;

    public AuthController(AuthService authService,
                          SecurityContextRepository securityContextRepository,
                          SessionAuthenticationStrategy sessionAuthenticationStrategy,
                          Clock clock) {
        this.authService = authService;
        this.securityContextRepository = securityContextRepository;
        this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
        this.clock = clock;
    }

    @PostMapping(value = "/register", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<AuthenticatedUser> register(@RequestBody AuthRequest request,
                                               HttpServletRequest httpRequest,
                                               HttpServletResponse httpResponse) {
        AuthenticatedUser user = authService.register(request.email(), request.password());
        startSession(user, httpRequest, httpResponse);
        return ResponseEntity.status(HttpStatus.CREATED).body(user);
    }

    /** Signs in an existing account. Failures come back from {@link AuthService#login} as {@link AuthFailureException}. */
    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<AuthenticatedUser> login(@RequestBody AuthRequest request,
                                            HttpServletRequest httpRequest,
                                            HttpServletResponse httpResponse) {
        AuthenticatedUser user = authService.login(request.email(), request.password());
        startSession(user, httpRequest, httpResponse);
        return ResponseEntity.ok(user);
    }

    /**
     * The signed-in user, for restoring the page after a reload (002 contracts). The security chain
     * answers a visitor with the JSON 401 before this method runs. The body is only {@code {id, email}}.
     */
    @GetMapping(value = "/me", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<AuthenticatedUser> me(@AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok(user);
    }

    /**
     * Stores the signed-in user in a new session. The session ID changes first (session fixation),
     * then the context is saved explicitly, because Spring Security 6 and later do not save it for
     * custom sign-in code.
     */
    private void startSession(AuthenticatedUser user, HttpServletRequest request, HttpServletResponse response) {
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                user, null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        sessionAuthenticationStrategy.onAuthentication(authentication, request, response);
        // Starts the absolute session limit (FR-011). Read by SessionAbsoluteTimeoutFilter.
        request.getSession().setAttribute(SessionAbsoluteTimeoutFilter.SIGNED_IN_AT, clock.instant());
        CsrfCookieFilter.writeCookie(request);
        securityContextRepository.saveContext(context, request, response);
    }

    /**
     * Maps each sign-up or sign-in failure to its status (002 research A-13). Only the four codes
     * that {@link AuthService} and the sign-in path raise are listed. The body uses the shared
     * {@link ApiError} shape, and {@code field} is set only for validation errors.
     */
    @ExceptionHandler(AuthFailureException.class)
    ResponseEntity<ApiError> authFailure(AuthFailureException ex) {
        ApiError body = new ApiError(ex.code(), ex.getMessage(), ex.retryAfterSeconds(), ex.field());
        ResponseEntity.BodyBuilder response = ResponseEntity.status(statusFor(ex.code()))
                .contentType(MediaType.APPLICATION_JSON);
        if (ex.code() == ChatErrorCode.RATE_LIMITED && ex.retryAfterSeconds() != null) {
            response.header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.retryAfterSeconds()));
        }
        return response.body(body);
    }

    private static HttpStatus statusFor(ChatErrorCode code) {
        return switch (code) {
            case WEAK_PASSWORD, INVALID_REQUEST -> HttpStatus.BAD_REQUEST;
            case INVALID_CREDENTIALS -> HttpStatus.UNAUTHORIZED;
            case EMAIL_UNAVAILABLE -> HttpStatus.CONFLICT;
            case RATE_LIMITED -> HttpStatus.TOO_MANY_REQUESTS;
            default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    }
}
