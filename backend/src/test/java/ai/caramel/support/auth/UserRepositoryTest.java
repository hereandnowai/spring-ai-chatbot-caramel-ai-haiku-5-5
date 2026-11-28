package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.caramel.support.TestcontainersConfiguration;
import ai.caramel.support.auth.UserRepository.UserAccount;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 002 data model: emails are stored trimmed and lower-cased, lookups are case-insensitive, and a
 * second account that differs only in case is refused by the unique index. All tests use random
 * local parts because every context shares one database.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@Import(TestcontainersConfiguration.class)
class UserRepositoryTest {

    @Autowired
    private UserRepository users;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void insertThenFindByLowerCaseEmailReturnsAccountWithHash() {
        String local = "Ana." + UUID.randomUUID();

        UserAccount inserted = users.insert(local + "@Example.com", "{argon2}test-hash");
        Optional<UserAccount> found = users.findByEmail((local + "@example.com").toLowerCase());

        assertThat(inserted.id()).isNotNull();
        assertThat(found).isPresent();
        assertThat(found.get().id()).isNotNull();
        assertThat(found.get().id()).isEqualTo(inserted.id());
        assertThat(found.get().passwordHash()).isEqualTo("{argon2}test-hash");
        assertThat(found.get().email()).isEqualTo(local.toLowerCase() + "@example.com");
    }

    @Test
    void findByEmailForUnknownAddressIsEmpty() {
        Optional<UserAccount> found = users.findByEmail("nobody." + UUID.randomUUID() + "@example.com");

        assertThat(found).isEmpty();
    }

    @Test
    void secondInsertThatDiffersOnlyInCaseIsRefused() {
        String local = "Ben." + UUID.randomUUID();
        users.insert(local + "@Example.com", "{argon2}first-hash");

        assertThatThrownBy(() -> users.insert(local.toUpperCase() + "@EXAMPLE.COM", "{argon2}second-hash"))
                .isInstanceOf(DuplicateKeyException.class);
    }
}
