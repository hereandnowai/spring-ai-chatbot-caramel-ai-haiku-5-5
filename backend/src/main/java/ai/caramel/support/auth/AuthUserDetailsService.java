package ai.caramel.support.auth;

import ai.caramel.support.auth.UserRepository.UserAccount;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/**
 * Loads accounts from PostgreSQL for sign-in. Defining this bean also stops Spring Boot from
 * creating a default user with a generated password that would be printed to the log (002 research
 * A-15, Constitution II).
 */
@Service
public class AuthUserDetailsService implements UserDetailsService {

    private static final List<GrantedAuthority> USER_AUTHORITIES =
            List.of(new SimpleGrantedAuthority("ROLE_USER"));

    private final UserRepository users;

    public AuthUserDetailsService(UserRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        UserAccount account = users.findByEmail(username)
                .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
        return new AccountUserDetails(account.id(), account.email(), account.passwordHash());
    }

    /** The signed-in account. The password hash is held only for the sign-in check. */
    public static final class AccountUserDetails extends User {

        private final UUID id;

        public AccountUserDetails(UUID id, String email, String passwordHash) {
            super(email, passwordHash, USER_AUTHORITIES);
            this.id = id;
        }

        public UUID id() {
            return id;
        }
    }
}
