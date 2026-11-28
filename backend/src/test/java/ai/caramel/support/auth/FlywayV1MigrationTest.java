package ai.caramel.support.auth;

import static org.assertj.core.api.Assertions.assertThat;

import ai.caramel.support.TestcontainersConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Constitution VI and 002 data model: the schema is created only by Flyway migration V1, and the
 * {@code users} table has the agreed columns and a unique index on {@code lower(email)}.
 */
@SpringBootTest(properties = "spring.ai.google.genai.api-key=test-key-not-real")
@Import(TestcontainersConfiguration.class)
class FlywayV1MigrationTest {

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private ChatModel chatModel;

    @Test
    void flywayRecordsVersionOneAsSuccessfulCreateUsers() {
        int count = jdbc.sql("""
                select count(*) from flyway_schema_history
                where version = '1' and description = 'create users' and success = true
                """).query(Integer.class).single();

        assertThat(count).isEqualTo(1);
    }

    @Test
    void usersTableHasTheAgreedColumns() {
        List<Column> columns = jdbc.sql("""
                select column_name, data_type, character_maximum_length, is_nullable
                from information_schema.columns
                where table_schema = current_schema() and table_name = 'users'
                """).query((rs, rowNum) -> new Column(
                        rs.getString(1),
                        rs.getString(2),
                        rs.getObject(3) == null ? null : ((Number) rs.getObject(3)).intValue(),
                        rs.getString(4)))
                .list();

        assertThat(columns).contains(
                new Column("id", "uuid", null, "NO"),
                new Column("email", "character varying", 254, "NO"),
                new Column("password_hash", "text", null, "NO"),
                new Column("created_at", "timestamp with time zone", null, "NO"));
    }

    @Test
    void usersTableHasUniqueIndexOnLowerEmail() {
        List<String> indexes = jdbc.sql("""
                select indexdef from pg_indexes
                where schemaname = current_schema() and tablename = 'users'
                """).query(String.class).list();

        assertThat(indexes).anyMatch(def -> def.contains("UNIQUE INDEX")
                && def.contains("lower(")
                && def.contains("email"));
    }

    private record Column(String name, String type, Integer maxLength, String nullable) {
    }
}
