package ai.caramel.support.auth;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Accounts in PostgreSQL (002 data model). Emails are stored trimmed and lower-cased, so lookups
 * compare the lower-cased address. The unique index on {@code lower(email)} is the final guard
 * against two accounts that differ only in case. A duplicate insert is not caught here: it
 * surfaces as {@link org.springframework.dao.DuplicateKeyException} for the caller to map.
 */
@Repository
public class UserRepository {

    private final JdbcClient jdbc;

    public UserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A stored account. The password hash is never returned to a client. */
    public record UserAccount(UUID id, String email, String passwordHash, Instant createdAt) {
    }

    public Optional<UserAccount> findByEmail(String email) {
        return jdbc.sql("select id, email, password_hash, created_at from users where lower(email) = :email")
                .param("email", normalize(email))
                .query((rs, rowNum) -> new UserAccount(
                        rs.getObject("id", UUID.class),
                        rs.getString("email"),
                        rs.getString("password_hash"),
                        rs.getTimestamp("created_at").toInstant()))
                .optional();
    }

    public UserAccount insert(String email, String passwordHash) {
        UUID id = UUID.randomUUID();
        String stored = normalize(email);
        Instant createdAt = jdbc.sql("insert into users (id, email, password_hash) values (?, ?, ?) returning created_at")
                .param(id)
                .param(stored)
                .param(passwordHash)
                .query((rs, rowNum) -> rs.getTimestamp(1).toInstant())
                .single();
        return new UserAccount(id, stored, passwordHash, createdAt);
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
