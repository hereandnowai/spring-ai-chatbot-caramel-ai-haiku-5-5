package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.caramel.support.TestcontainersConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Constitution VI: passwords are stored only as hashes from the delegating encoder (Argon2id). The
 * raw password never reaches the database row or the response body.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PasswordStorageTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void registerStoresOnlyAnArgon2HashOfThePassword() throws Exception {
        String email = "storage." + UUID.randomUUID() + "@example.com";
        String password = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String body = "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";

        MvcResult result = mvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();

        String stored = jdbc.sql("select password_hash from users where lower(email) = :email")
                .param("email", email)
                .query(String.class)
                .single();

        assertThat(stored).startsWith("{argon2}");
        assertThat(stored).doesNotContain(password);
        assertThat(passwordEncoder.matches(password, stored)).isTrue();
        assertThat(result.getResponse().getContentAsString()).doesNotContain(password);
        assertThat(result.getResponse().getContentAsString()).doesNotContain(stored);
    }
}
