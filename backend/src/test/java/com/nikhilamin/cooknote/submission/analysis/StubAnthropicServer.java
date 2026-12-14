package com.nikhilamin.cooknote.submission.analysis;

import com.nikhilamin.cooknote.CookNoteApplication;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.PostgresTestcontainer.ConnectionDetails;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * A stand-in for the Anthropic Messages API on the loopback interface (012 research R12), so the
 * real SDK and Spring AI code paths run without a key or a paid call. Answers are queued; every
 * request body is recorded.
 */
public class StubAnthropicServer implements AutoCloseable {

    public static final String KEY = "sk-test-not-a-real-key";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** One canned answer. */
    public record Reply(int status, String body, Duration delay) {

        public Reply after(Duration delay) {
            return new Reply(status, body, delay);
        }
    }

    /** A finished answer whose only content block is {@code text}. */
    public static Reply success(String text, int inputTokens, int outputTokens) {
        return message("end_turn", text, inputTokens, outputTokens);
    }

    /** An answer with the given stop reason; a null text means no content blocks at all. */
    public static Reply message(String stopReason, String text, int inputTokens, int outputTokens) {
        String content = text == null ? "[]" : "[{\"type\":\"text\",\"text\":" + JSON.writeValueAsString(text) + "}]";
        String body = "{\"id\":\"msg_stub\",\"type\":\"message\",\"role\":\"assistant\","
                + "\"model\":\"claude-haiku-5-5\",\"content\":" + content + ",\"stop_reason\":\"" + stopReason
                + "\",\"stop_sequence\":null,\"usage\":{\"input_tokens\":" + inputTokens + ",\"output_tokens\":"
                + outputTokens + "}}";
        return new Reply(200, body, Duration.ZERO);
    }

    /** A finished answer that reasons first, as adaptive thinking does. */
    public static Reply thoughtThenText(String thought, String text, int inputTokens, int outputTokens) {
        String body = "{\"id\":\"msg_stub\",\"type\":\"message\",\"role\":\"assistant\","
                + "\"model\":\"claude-haiku-5-5\",\"content\":[{\"type\":\"thinking\",\"thinking\":"
                + JSON.writeValueAsString(thought) + ",\"signature\":\"sig\"},{\"type\":\"text\",\"text\":"
                + JSON.writeValueAsString(text) + "}],\"stop_reason\":\"end_turn\",\"stop_sequence\":null,"
                + "\"usage\":{\"input_tokens\":" + inputTokens + ",\"output_tokens\":" + outputTokens + "}}";
        return new Reply(200, body, Duration.ZERO);
    }

    public static Reply error(int status, String type) {
        String body = "{\"type\":\"error\",\"error\":{\"type\":\"" + type + "\",\"message\":\"stub error\"}}";
        return new Reply(status, body, Duration.ZERO);
    }

    public static Reply invalidJson() {
        return new Reply(200, "{\"id\":\"msg_stub\",\"type\":", Duration.ZERO);
    }

    private final HttpServer server;
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private final Queue<Reply> replies = new ConcurrentLinkedQueue<>();
    private final List<String> requests = new CopyOnWriteArrayList<>();

    public StubAnthropicServer() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        server.setExecutor(threads);
        server.createContext("/", this::handle);
        server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void enqueue(Reply reply) {
        replies.add(reply);
    }

    /** The request bodies received so far, oldest first. */
    public List<String> requests() {
        return new ArrayList<>(requests);
    }

    public int calls() {
        return requests.size();
    }

    /** Forgets queued answers and recorded requests. */
    public void reset() {
        replies.clear();
        requests.clear();
    }

    /**
     * Starts the whole application with the live analyzer pointed at this stub and the poller off.
     * The caller closes it.
     */
    public ConfigurableApplicationContext startApplication(String... extraArguments) {
        ConnectionDetails db = PostgresTestcontainer.connectionDetails();
        List<String> arguments = new ArrayList<>(List.of(
                "--server.port=0",
                "--cooknote.ai.analyzer=claude",
                "--cooknote.ai.api-key=" + KEY,
                "--cooknote.ai.base-url=" + baseUrl(),
                "--spring.datasource.url=" + db.jdbcUrl(),
                "--spring.datasource.username=" + db.username(),
                "--spring.datasource.password=" + db.password()));
        arguments.addAll(List.of(extraArguments));
        return new SpringApplicationBuilder(CookNoteApplication.class)
                .profiles("test")
                .run(arguments.toArray(String[]::new));
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            Reply reply = replies.poll();
            if (reply == null) {
                reply = error(500, "api_error");
            }
            Thread.sleep(reply.delay());
            byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("content-type", "application/json");
            exchange.sendResponseHeaders(reply.status(), body.length);
            exchange.getResponseBody().write(body);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        server.stop(0);
        threads.shutdownNow();
    }
}
