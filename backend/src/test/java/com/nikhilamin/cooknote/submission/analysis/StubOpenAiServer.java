package com.nikhilamin.cooknote.submission.analysis;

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
import tools.jackson.databind.json.JsonMapper;

/**
 * A stand-in for an OpenAI-compatible service such as Groq, on the loopback interface (013 research
 * R10), so the real SDK and Spring AI code paths run without a key or a paid call. It gives the
 * scripted answers first, and then those of {@link SimulatedRecipeAnswers} (014 research R7).
 */
public class StubOpenAiServer implements AutoCloseable {

    public static final String KEY = "sk-test-openai-not-a-real-key";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** One canned answer. */
    public record Reply(int status, String body, Duration delay) {

        public Reply after(Duration delay) {
            return new Reply(status, body, delay);
        }
    }

    /** One request: where it went, whether it was signed, and what it said. */
    public record Received(String path, boolean authorized, String body) {}

    public static Reply success(String text, int inputTokens, int outputTokens) {
        return finished("stop", text, inputTokens, outputTokens);
    }

    public static Reply finished(String finishReason, String text, int inputTokens, int outputTokens) {
        return completion(
                choice(finishReason, text),
                ",\"usage\":{\"prompt_tokens\":" + inputTokens + ",\"completion_tokens\":" + outputTokens
                        + ",\"total_tokens\":" + (inputTokens + outputTokens) + "}");
    }

    public static Reply withoutUsage(String text) {
        return completion(choice("stop", text), "");
    }

    public static Reply withoutChoices() {
        return completion("", "");
    }

    public static Reply error(int status) {
        return new Reply(
                status, "{\"error\":{\"message\":\"stub error\",\"type\":\"stub\",\"code\":null}}", Duration.ZERO);
    }

    public static Reply invalidJson() {
        return new Reply(200, "{\"id\":\"chatcmpl\",\"object\":", Duration.ZERO);
    }

    private static String choice(String finishReason, String text) {
        return "{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":" + JSON.writeValueAsString(text)
                + ",\"refusal\":null},\"finish_reason\":\"" + finishReason + "\",\"logprobs\":null}";
    }

    private static Reply completion(String choices, String usage) {
        String body = "{\"id\":\"chatcmpl-stub\",\"object\":\"chat.completion\",\"created\":1,"
                + "\"model\":\"served-model\",\"choices\":[" + choices + "]" + usage + "}";
        return new Reply(200, body, Duration.ZERO);
    }

    private final HttpServer server;
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private final Queue<Reply> replies = new ConcurrentLinkedQueue<>();
    private final List<Received> requests = new CopyOnWriteArrayList<>();
    private final SimulatedRecipeAnswers simulated = new SimulatedRecipeAnswers();

    public StubOpenAiServer() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        server.setExecutor(threads);
        server.createContext("/", this::handle);
        server.start();
    }

    /** As {@code COOKNOTE_AI_BASE_URL} is written for these services: with {@code /v1}. */
    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    public void enqueue(Reply reply) {
        replies.add(reply);
    }

    /** The requests received so far, oldest first. */
    public List<Received> requests() {
        return new ArrayList<>(requests);
    }

    public int calls() {
        return requests.size();
    }

    public void reset() {
        replies.clear();
        requests.clear();
        simulated.reset();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(new Received(path, exchange.getRequestHeaders().getFirst("authorization") != null, request));
            Reply reply = replies.poll();
            if (reply == null) {
                reply = path.equals("/v1/chat/completions") ? simulated.answer(request) : error(404);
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
