package ai.caramel.support.live;

import static org.assertj.core.api.Assertions.assertThat;

import ai.caramel.support.TestcontainersConfiguration;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import reactor.core.publisher.Flux;

/**
 * Research spike R-1 (specs/003-thinking-answer-bubbles/research.md). Streams real support
 * questions and records, per call shape: the model the provider actually used, how many thought
 * and answer parts arrived, the finish reason, time to first part, and any provider error.
 *
 * <p>Call shapes:
 * <ul>
 *   <li>A: raw {@link ChatModel}, per-request options with an explicit model and
 *       {@code includeThoughts(true)}, at two output budgets (1024 configured, 2048 proposed).</li>
 *   <li>B: raw {@link ChatModel}, no per-request options, thoughts requested only through the
 *       property {@code spring.ai.google.genai.chat.include-thoughts=true}.</li>
 *   <li>C: {@link ChatClient}, per-request options {@code includeThoughts(false)} with no model.
 *       Checks whether the options builder overrides the configured model.</li>
 *   <li>D: {@link ChatClient}, per-request options {@code includeThoughts(false)} with the model
 *       taken from configuration. Checks that thoughts are off and the configured model is used.</li>
 * </ul>
 *
 * <p>This is a measurement, not a regression gate. It writes {@code target/thinking-spike/report.txt}
 * and prints the same lines. It never logs the API key. Provider error text is recorded only after
 * key-shaped strings are redacted, and only in that local report.
 *
 * <p>Skipped unless {@code GOOGLE_API_KEY} is set. Never runs in CI.
 */
@SpringBootTest(properties = "spring.ai.google.genai.chat.include-thoughts=false")
@Import(TestcontainersConfiguration.class)
@EnabledIfEnvironmentVariable(named = "GOOGLE_API_KEY", matches = ".+")
class ThinkingSmokeIT {

    private static final String CONFIGURED_MODEL = "gemma-4-26b-a4b-it";

    private static final List<String> QUESTIONS = List.of(
            "I get HTTP 429 errors after a short burst of requests. What should I check first?",
            "Why is my streamed reply taking eight seconds before the first word appears?",
            "Can I use one API key from two services at the same time, and how do rate limits apply?",
            "My answers come back cut off mid-sentence. What settings control reply length?",
            "Which model should I pick for short support chat replies where latency matters most?",
            "A request returns 400 with an invalid JSON body error. What should I compare against the docs?");

    /** Budgets compared: the configured 1024 on every question, and the proposed 2048 on the first two. */
    private static final List<Integer> OUTPUT_BUDGETS = List.of(1024, 2048);

    @Autowired
    ChatModel chatModel;

    @Autowired
    ChatClient.Builder chatClientBuilder;

    @Test
    void recordsThoughtAndAnswerPartsPerCallShape() throws IOException {
        String persona = readPersona();
        ChatClient chatClient = chatClientBuilder.build();
        List<String> report = new ArrayList<>();
        report.add("ThinkingSmokeIT " + Instant.now() + " configured model=" + CONFIGURED_MODEL);

        int withThoughts = 0;
        int explicitRuns = 0;
        for (int q = 0; q < QUESTIONS.size(); q++) {
            String question = QUESTIONS.get(q);
            for (int budget : OUTPUT_BUDGETS) {
                if (budget == 2048 && q >= 2) {
                    continue;
                }
                Outcome outcome = run("A explicit-model budget=" + budget, () -> chatModel.stream(new Prompt(
                        List.of(new SystemMessage(persona), new UserMessage(question)),
                        GoogleGenAiChatOptions.builder()
                                .model(CONFIGURED_MODEL)
                                .includeThoughts(true)
                                .maxOutputTokens(budget)
                                .build())), question);
                report.add(outcome.describe());
                withThoughts += outcome.thoughtParts() > 0 ? 1 : 0;
                explicitRuns++;
            }
        }

        report.add(run("B no per-request options (class property include-thoughts=false in the latest run)", () -> chatModel.stream(new Prompt(
                List.of(new SystemMessage(persona), new UserMessage(QUESTIONS.get(0))))),
                QUESTIONS.get(0)).describe());

        report.add(run("C client options includeThoughts(false) NO model", () -> chatClient.prompt()
                        .system(persona)
                        .user(QUESTIONS.get(0))
                        .options(GoogleGenAiChatOptions.builder().includeThoughts(false))
                        .stream()
                        .chatResponse(),
                QUESTIONS.get(0)).describe());

        report.add(run("D client options includeThoughts(false) WITH configured model", () -> chatClient.prompt()
                        .system(persona)
                        .user(QUESTIONS.get(0))
                        .options(GoogleGenAiChatOptions.builder()
                                .model(CONFIGURED_MODEL)
                                .includeThoughts(false))
                        .stream()
                        .chatResponse(),
                QUESTIONS.get(0)).describe());

        report.add("SUMMARY explicit-model runs with thought parts=" + withThoughts + " of " + explicitRuns);

        writeReport(report);
        report.forEach(System.out::println);

        // Records the outcome; the route is chosen from the report, not asserted here.
        assertThat(report).hasSizeGreaterThan(1);
    }

    /**
     * Disabled-thinking shapes (FR-023). Checks whether a per-request {@code includeThoughts(false)}
     * stops thought parts, and whether {@code thinkingBudget(0)} is accepted by Gemma. Written to
     * {@code target/thinking-spike/disabled-report.txt}. Retries a transient 503 up to three times.
     */
    @Test
    void recordsDisabledThinkingShapes() throws IOException {
        String persona = readPersona();
        String question = QUESTIONS.get(0);
        List<String> report = new ArrayList<>();
        report.add("ThinkingSmokeIT disabled shapes " + Instant.now() + " configured model=" + CONFIGURED_MODEL);

        report.add(retryOn503(() -> run("E raw per-request includeThoughts(false)", () -> chatModel.stream(new Prompt(
                List.of(new SystemMessage(persona), new UserMessage(question)),
                GoogleGenAiChatOptions.builder()
                        .model(CONFIGURED_MODEL)
                        .includeThoughts(false)
                        .build())), question)).describe());

        report.add(retryOn503(() -> run("F raw includeThoughts(false) + thinkingBudget(0)", () -> chatModel.stream(new Prompt(
                List.of(new SystemMessage(persona), new UserMessage(question)),
                GoogleGenAiChatOptions.builder()
                        .model(CONFIGURED_MODEL)
                        .includeThoughts(false)
                        .thinkingBudget(0)
                        .build())), question)).describe());

        writeReportTo("disabled-report.txt", report);
        report.forEach(System.out::println);
        assertThat(report).hasSizeGreaterThan(1);
    }

    /**
     * Property {@code include-thoughts=false} for the whole context (this class), so any thought
     * parts seen here come from the model or from a per-request override. Checks H (no per-request
     * options), I (per-request includeThoughts(false)), J (per-request includeThoughts(true), to prove
     * the override works in this direction). Records native usage (thoughts token count) for each.
     */
    @Test
    void recordsPropertyOffShapes() throws IOException {
        String persona = readPersona();
        String question = QUESTIONS.get(0);
        List<String> report = new ArrayList<>();
        report.add("ThinkingSmokeIT property-off shapes " + Instant.now() + " configured model=" + CONFIGURED_MODEL);

        report.add(retryOn503(() -> run("H property=false, no per-request options", () -> chatModel.stream(new Prompt(
                List.of(new SystemMessage(persona), new UserMessage(question)))), question)).describe());

        report.add(retryOn503(() -> run("I property=false, per-request includeThoughts(false)", () -> chatModel.stream(new Prompt(
                List.of(new SystemMessage(persona), new UserMessage(question)),
                GoogleGenAiChatOptions.builder().model(CONFIGURED_MODEL).includeThoughts(false).build())), question)).describe());

        report.add(retryOn503(() -> run("J property=false, per-request includeThoughts(true)", () -> chatModel.stream(new Prompt(
                List.of(new SystemMessage(persona), new UserMessage(question)),
                GoogleGenAiChatOptions.builder().model(CONFIGURED_MODEL).includeThoughts(true)
                        .maxOutputTokens(1024).build())), question)).describe());

        for (int q = 1; q < QUESTIONS.size() - 1; q++) {
            String extra = QUESTIONS.get(q);
            report.add(retryOn503(() -> run("K property=false, budget=1024 token count", () -> chatModel.stream(new Prompt(
                    List.of(new SystemMessage(persona), new UserMessage(extra)),
                    GoogleGenAiChatOptions.builder().model(CONFIGURED_MODEL).maxOutputTokens(1024).build())), extra)).describe());
        }

        writeReportTo("property-off-report.txt", report);
        report.forEach(System.out::println);
        assertThat(report).hasSizeGreaterThan(1);
    }

    /**
     * Latency and output cap (research.md R-5). Measures the time to the first ANSWER part with
     * thinking on, and whether a long answer is cut at 1024 and not at 2048 (finishReason
     * MAX_TOKENS). Written to {@code target/thinking-spike/cap-report.txt}.
     */
    @Test
    void recordsAnswerLatencyAndOutputCap() throws IOException {
        String persona = readPersona();
        String question = QUESTIONS.get(0);
        String longQuestion = "Write a complete troubleshooting guide for HTTP 429 rate limits. Cover the causes, "
                + "a backoff example in Python, a table of the related status codes, and a checklist. Be thorough.";
        List<String> report = new ArrayList<>();
        report.add("ThinkingSmokeIT cap and answer latency " + Instant.now() + " configured model=" + CONFIGURED_MODEL);

        report.add(retryOn503(() -> run("M short question budget=1024", () -> chatModel.stream(new Prompt(
                List.of(new SystemMessage(persona), new UserMessage(question)),
                GoogleGenAiChatOptions.builder().model(CONFIGURED_MODEL).maxOutputTokens(1024).build())), question)).describe());

        for (int budget : List.of(1024, 2048)) {
            report.add(retryOn503(() -> run("L long answer budget=" + budget, () -> chatModel.stream(new Prompt(
                    List.of(new SystemMessage(persona), new UserMessage(longQuestion)),
                    GoogleGenAiChatOptions.builder().model(CONFIGURED_MODEL).includeThoughts(true)
                            .maxOutputTokens(budget).build())), longQuestion)).describe());
        }

        writeReportTo("cap-report.txt", report);
        report.forEach(System.out::println);
        assertThat(report).hasSizeGreaterThan(1);
    }

    /** Total wall-clock time of the long answer at 2048 with thinking on (60 s reply deadline, FR-044). */
    @Test
    void recordsLongReplyTotalTime() throws IOException {
        String persona = readPersona();
        String longQuestion = "Write a complete troubleshooting guide for HTTP 429 rate limits. Cover the causes, "
                + "a backoff example in Python, a table of the related status codes, and a checklist. Be thorough.";
        List<String> report = new ArrayList<>();
        report.add("ThinkingSmokeIT long reply total time " + Instant.now() + " configured model=" + CONFIGURED_MODEL);
        report.add(retryOn503(() -> run("N long answer budget=2048 (repeat)", () -> chatModel.stream(new Prompt(
                List.of(new SystemMessage(persona), new UserMessage(longQuestion)),
                GoogleGenAiChatOptions.builder().model(CONFIGURED_MODEL).includeThoughts(true)
                        .maxOutputTokens(2048).build())), longQuestion)).describe());
        writeReportTo("long-reply-report.txt", report);
        report.forEach(System.out::println);
        assertThat(report).hasSizeGreaterThan(1);
    }

    /** Does the answer stop mid-sentence at 1024 with thinking on? Records the answer tail. */
    @Test
    void recordsAnswerTailAtBudgets() throws IOException {
        String persona = readPersona();
        String longQuestion = "Write a complete troubleshooting guide for HTTP 429 rate limits. Cover the causes, "
                + "a backoff example in Python, a table of the related status codes, and a checklist. Be thorough.";
        List<String> report = new ArrayList<>();
        report.add("ThinkingSmokeIT answer tails " + Instant.now() + " configured model=" + CONFIGURED_MODEL);
        for (int budget : List.of(1024, 2048)) {
            report.add(retryOn503(() -> run("T long answer budget=" + budget, () -> chatModel.stream(new Prompt(
                    List.of(new SystemMessage(persona), new UserMessage(longQuestion)),
                    GoogleGenAiChatOptions.builder().model(CONFIGURED_MODEL).includeThoughts(true)
                            .maxOutputTokens(budget).build())), longQuestion)).describe());
        }
        writeReportTo("answer-tail-report.txt", report);
        report.forEach(System.out::println);
        assertThat(report).hasSizeGreaterThan(1);
    }

    private Outcome retryOn503(Supplier<Outcome> attempt) {
        Outcome outcome = attempt.get();
        for (int retry = 0; retry < 3 && outcome.error() != null && outcome.error().contains("status=503"); retry++) {
            try {
                Thread.sleep(8000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            outcome = attempt.get();
        }
        return outcome;
    }

    private Outcome run(String label, Supplier<Flux<ChatResponse>> call, String question) {
        Instant started = Instant.now();
        Instant[] firstPart = new Instant[1];
        Instant[] firstAnswer = new Instant[1];
        StringBuilder answerText = new StringBuilder();
        int thoughts = 0;
        int answers = 0;
        int thoughtChars = 0;
        int answerChars = 0;
        String finishReason = "none";
        String model = "none";
        String completionTokens = "none";
        String nativeUsage = "none";
        String error = null;

        try {
            List<ChatResponse> responses = call.get()
                    .doOnNext(response -> {
                        if (firstPart[0] == null && hasAnyText(response)) {
                            firstPart[0] = Instant.now();
                        }
                        if (firstAnswer[0] == null && hasAnswerText(response)) {
                            firstAnswer[0] = Instant.now();
                        }
                    })
                    .collectList()
                    .block(Duration.ofSeconds(90));
            for (ChatResponse response : responses == null ? List.<ChatResponse>of() : responses) {
                if (response.getMetadata() != null && response.getMetadata().getModel() != null) {
                    model = response.getMetadata().getModel();
                }
                if (response.getMetadata() != null && response.getMetadata().getUsage() != null
                        && response.getMetadata().getUsage().getCompletionTokens() != null) {
                    completionTokens = String.valueOf(response.getMetadata().getUsage().getCompletionTokens());
                }
                if (response.getMetadata() != null && response.getMetadata().getUsage() != null
                        && response.getMetadata().getUsage().getNativeUsage() instanceof
                        com.google.genai.types.GenerateContentResponseUsageMetadata usage) {
                    nativeUsage = "candidates=" + usage.candidatesTokenCount().orElse(-1)
                            + " thoughts=" + usage.thoughtsTokenCount().orElse(-1)
                            + " total=" + usage.totalTokenCount().orElse(-1);
                }
                for (Generation generation : response.getResults()) {
                    String text = generation.getOutput().getText();
                    if (text == null || text.isEmpty()) {
                        continue;
                    }
                    if (Boolean.TRUE.equals(generation.getOutput().getMetadata().get("isThought"))) {
                        thoughts++;
                        thoughtChars += text.length();
                    } else {
                        answers++;
                        answerChars += text.length();
                        answerText.append(text);
                    }
                    String reason = generation.getMetadata().getFinishReason();
                    if (reason != null && !reason.isBlank()) {
                        finishReason = reason;
                    }
                }
            }
        } catch (RuntimeException e) {
            error = describeFailure(e);
        }

        long firstMillis = firstPart[0] == null ? -1 : Duration.between(started, firstPart[0]).toMillis();
        long firstAnswerMillis = firstAnswer[0] == null ? -1 : Duration.between(started, firstAnswer[0]).toMillis();
        long totalMillis = Duration.between(started, Instant.now()).toMillis();
        String tail = answerText.length() <= 60 ? answerText.toString()
                : "..." + answerText.substring(answerText.length() - 60);
        return new Outcome(label, model, thoughts, answers, thoughtChars, answerChars,
                finishReason, completionTokens, nativeUsage, firstMillis, firstAnswerMillis, totalMillis,
                tail.replace("\n", "\\n"), error, question);
    }

    /**
     * Walks the cause chain and reports each class, with the HTTP status for SDK errors. The message
     * of the deepest message-bearing cause is included, redacted and truncated.
     */
    static String describeFailure(Throwable error) {
        StringBuilder chain = new StringBuilder();
        Throwable current = error;
        String rootMessage = null;
        for (int depth = 0; current != null && depth < 8; depth++) {
            if (chain.length() > 0) {
                chain.append(" <- ");
            }
            chain.append(current.getClass().getSimpleName());
            if (current instanceof com.google.genai.errors.ClientException client) {
                chain.append("[status=").append(client.code()).append(']');
            } else if (current instanceof com.google.genai.errors.ServerException server) {
                chain.append("[status=").append(server.code()).append(']');
            }
            if (current.getMessage() != null) {
                rootMessage = current.getMessage();
            }
            current = current.getCause();
        }
        String message = rootMessage == null ? "" : redact(rootMessage);
        if (message.length() > 300) {
            message = message.substring(0, 300) + "...";
        }
        return chain + " message=\"" + message + "\"";
    }

    private static String redact(String text) {
        String redacted = text.replaceAll("AIza[0-9A-Za-z_-]{35}", "[redacted-key]");
        String key = System.getenv("GOOGLE_API_KEY");
        return key == null || key.isBlank() ? redacted : redacted.replace(key, "[redacted-key]");
    }

    private static boolean hasAnswerText(ChatResponse response) {
        return response.getResults().stream().anyMatch(g -> g.getOutput().getText() != null
                && !g.getOutput().getText().isEmpty()
                && !Boolean.TRUE.equals(g.getOutput().getMetadata().get("isThought")));
    }

    private static boolean hasAnyText(ChatResponse response) {
        return response.getResults().stream()
                .anyMatch(g -> g.getOutput().getText() != null && !g.getOutput().getText().isEmpty());
    }

    private static String readPersona() throws IOException {
        try (InputStream in = new ClassPathResource("prompts/support-system.st").getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void writeReport(List<String> lines) throws IOException {
        writeReportTo("report.txt", lines);
    }

    private static void writeReportTo(String name, List<String> lines) throws IOException {
        Path dir = Path.of("target", "thinking-spike");
        Files.createDirectories(dir);
        Files.write(dir.resolve(name), lines, StandardCharsets.UTF_8);
    }

    private record Outcome(
            String label,
            String model,
            int thoughtParts,
            int answerParts,
            int thoughtChars,
            int answerChars,
            String finishReason,
            String completionTokens,
            String nativeUsage,
            long firstPartMillis,
            long firstAnswerMillis,
            long totalMillis,
            String answerTail,
            String error,
            String question) {

        String describe() {
            return label
                    + " | model=" + model
                    + " thoughtParts=" + thoughtParts
                    + " answerParts=" + answerParts
                    + " thoughtChars=" + thoughtChars
                    + " answerChars=" + answerChars
                    + " finishReason=" + finishReason
                    + " completionTokens=" + completionTokens
                    + " native=" + nativeUsage
                    + " firstPartMs=" + firstPartMillis
                    + " firstAnswerMs=" + firstAnswerMillis
                    + " totalMs=" + totalMillis
                    + " answerTail=\"" + answerTail + "\""
                    + " error=" + (error == null ? "none" : error)
                    + " question=\"" + question + "\"";
        }
    }
}
