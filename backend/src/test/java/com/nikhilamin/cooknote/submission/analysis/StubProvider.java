package com.nikhilamin.cooknote.submission.analysis;

import java.time.Duration;
import java.util.List;

/** Either included provider kind behind one face, so both run the same scenarios. */
public abstract class StubProvider implements AutoCloseable {

    public enum Kind {
        OPENAI,
        ANTHROPIC;

        public StubProvider start() {
            return this == OPENAI ? new OpenAi() : new Anthropic();
        }
    }

    /** The provider ID, as usage rows name it. */
    public abstract String id();

    /** The model recorded for a successful answer. */
    public abstract String servedModel();

    /** Settings as {@code .env} would give them, with the selector the test profile overrides. */
    public abstract List<String> settings();

    public abstract void success(String text, int inputTokens, int outputTokens);

    public abstract void slow(String text, Duration delay);

    public abstract void truncated(int inputTokens, int outputTokens);

    public abstract void refused(int inputTokens, int outputTokens);

    public abstract void error(int status);

    public abstract void unreadable();

    public abstract int calls();

    public abstract String lastRequest();

    public abstract void reset();

    @Override
    public abstract void close();

    static final class OpenAi extends StubProvider {
        private final StubOpenAiServer stub = new StubOpenAiServer();

        @Override
        public String id() {
            return "openai";
        }

        @Override
        public String servedModel() {
            return "served-model";
        }

        @Override
        public List<String> settings() {
            return List.of(
                    "--spring.ai.model.chat=openai",
                    "--COOKNOTE_AI_MODEL=configured-model",
                    "--COOKNOTE_AI_BASE_URL=" + stub.baseUrl(),
                    "--COOKNOTE_AI_API_KEY=" + StubOpenAiServer.KEY);
        }

        @Override
        public void success(String text, int inputTokens, int outputTokens) {
            stub.enqueue(StubOpenAiServer.success(text, inputTokens, outputTokens));
        }

        @Override
        public void slow(String text, Duration delay) {
            stub.enqueue(StubOpenAiServer.success(text, 1, 1).after(delay));
        }

        @Override
        public void truncated(int inputTokens, int outputTokens) {
            stub.enqueue(StubOpenAiServer.finished("length", "{\"na", inputTokens, outputTokens));
        }

        @Override
        public void refused(int inputTokens, int outputTokens) {
            stub.enqueue(StubOpenAiServer.finished("content_filter", "no", inputTokens, outputTokens));
        }

        @Override
        public void error(int status) {
            stub.enqueue(StubOpenAiServer.error(status));
        }

        @Override
        public void unreadable() {
            stub.enqueue(StubOpenAiServer.invalidJson());
        }

        @Override
        public int calls() {
            return stub.calls();
        }

        @Override
        public String lastRequest() {
            return stub.requests().getLast().body();
        }

        @Override
        public void reset() {
            stub.reset();
        }

        @Override
        public void close() {
            stub.close();
        }
    }

    static final class Anthropic extends StubProvider {
        private final StubAnthropicServer stub = new StubAnthropicServer();

        @Override
        public String id() {
            return "anthropic";
        }

        @Override
        public String servedModel() {
            return "claude-haiku-5-5";
        }

        @Override
        public List<String> settings() {
            return stub.settings();
        }

        @Override
        public void success(String text, int inputTokens, int outputTokens) {
            stub.enqueue(StubAnthropicServer.success(text, inputTokens, outputTokens));
        }

        @Override
        public void slow(String text, Duration delay) {
            stub.enqueue(StubAnthropicServer.success(text, 1, 1).after(delay));
        }

        @Override
        public void truncated(int inputTokens, int outputTokens) {
            stub.enqueue(StubAnthropicServer.message("max_tokens", "{\"na", inputTokens, outputTokens));
        }

        @Override
        public void refused(int inputTokens, int outputTokens) {
            stub.enqueue(StubAnthropicServer.message("refusal", "no", inputTokens, outputTokens));
        }

        @Override
        public void error(int status) {
            stub.enqueue(StubAnthropicServer.error(status, "api_error"));
        }

        @Override
        public void unreadable() {
            stub.enqueue(StubAnthropicServer.invalidJson());
        }

        @Override
        public int calls() {
            return stub.calls();
        }

        @Override
        public String lastRequest() {
            return stub.requests().getLast();
        }

        @Override
        public void reset() {
            stub.reset();
        }

        @Override
        public void close() {
            stub.close();
        }
    }
}
