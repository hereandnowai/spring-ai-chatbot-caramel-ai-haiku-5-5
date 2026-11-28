package ai.caramel.support.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Constitution V: the chat layer receives a user ID string and never depends on how that ID was
 * obtained. Spring Security stays in the {@code auth} and {@code web} packages.
 */
class ChatLayerHasNoSecurityImportsTest {

    private static final Path CHAT_SOURCES = Path.of("src/main/java/ai/caramel/support/chat");

    @Test
    void noChatSourceFileReferencesSpringSecurity() throws IOException {
        List<String> offenders;
        try (Stream<Path> files = Files.walk(CHAT_SOURCES)) {
            offenders = files
                    .filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> contains(path, "org.springframework.security"))
                    .map(path -> path.getFileName().toString())
                    .toList();
        }
        assertThat(offenders).isEmpty();
    }

    private static boolean contains(Path path, String text) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8).contains(text);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + path.getFileName(), e);
        }
    }
}
