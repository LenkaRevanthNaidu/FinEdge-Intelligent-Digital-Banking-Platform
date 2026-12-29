package com.finedge;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/** Answers in the format of Groq's chat endpoint, so tests need no key and use up no free limit. */
public class FakeLlm {

    public static final String KEY = "fake-llm-key";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpServer server;
    /** The bodies of all requests, to check what leaves the bank. */
    public final List<String> requests = new CopyOnWriteArrayList<>();
    public volatile String answer;
    /** Names of the tools that the LLM chooses instead of writing. */
    public volatile List<String> tools;
    public volatile int status;

    FakeLlm() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        server.createContext("/v1/chat/completions", this::answer);
        server.setExecutor(Executors.newCachedThreadPool(Thread.ofPlatform().daemon().factory()));
        server.start();
        reset();
    }

    public final void reset() {
        requests.clear();
        answer = "It is in the policy [1].";
        tools = List.of();
        status = 200;
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public String lastRequest() {
        return requests.getLast();
    }

    private void answer(HttpExchange exchange) throws IOException {
        requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        boolean known = ("Bearer " + KEY).equals(exchange.getRequestHeaders().getFirst("Authorization"));
        byte[] body = body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(known ? status : 401, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    private String body() throws JsonProcessingException {
        Map<String, Object> message = tools.isEmpty() ? Map.of("role", "assistant", "content", answer)
                : Map.of("role", "assistant", "tool_calls", tools.stream().map(tool -> Map.of("id", "call_" + tool,
                        "type", "function", "function", Map.of("name", tool, "arguments", "{}"))).toList());
        return JSON.writeValueAsString(Map.of("id", "chatcmpl-1", "object", "chat.completion", "created", 1,
                "model", "fake", "choices", List.of(Map.of("index", 0, "message", message,
                        "finish_reason", tools.isEmpty() ? "stop" : "tool_calls")),
                "usage", Map.of("prompt_tokens", 1, "completion_tokens", 1, "total_tokens", 2)));
    }
}
