package com.finedge;

import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Answers like the three Razorpay endpoints that FinEdge uses, so tests need no keys and no internet. */
public class FakeRazorpay {

    public static final String KEY_ID = "rzp_test_fake";
    public static final String KEY_SECRET = "fake-key-secret";
    public static final String WEBHOOK_SECRET = "fake-webhook-secret";

    private record Payment(String id, String orderId, long amount, String status) {

        String json() {
            return """
                    {"id":"%s","entity":"payment","amount":%d,"currency":"INR","status":"%s","order_id":"%s"}"""
                    .formatted(id, amount, status, orderId);
        }
    }

    private final Map<String, Long> orders = new ConcurrentHashMap<>();
    private final Map<String, Payment> payments = new ConcurrentHashMap<>();
    private final HttpServer server;

    /** While true, every request fails as if Razorpay had an outage. */
    public volatile boolean down;

    FakeRazorpay() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        server.createContext("/v1/", this::answer);
        server.setExecutor(Executors.newCachedThreadPool(Thread.ofPlatform().daemon().factory()));
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /** What happens in Razorpay's window. The status is captured, authorized or failed. Returns the payment id. */
    public String pay(String orderId, String status) {
        return pay(orderId, status, orders.get(orderId));
    }

    public String pay(String orderId, String status, long paise) {
        String id = "pay_" + UUID.randomUUID().toString().substring(0, 14);
        payments.put(id, new Payment(id, orderId, paise, status));
        return id;
    }

    public String statusOf(String paymentId) {
        return payments.get(paymentId).status();
    }

    public String webhook(String event, String paymentId) {
        return """
                {"entity":"event","event":"%s","payload":{"payment":{"entity":%s}}}"""
                .formatted(event, payments.get(paymentId).json());
    }

    public static String sign(String message, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
    }

    private void answer(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String[] path = exchange.getRequestURI().getPath().split("/");   // "", v1, orders, id, payments
        String login = "Basic " + Base64.getEncoder().encodeToString(
                (KEY_ID + ":" + KEY_SECRET).getBytes(StandardCharsets.UTF_8));
        if (down) {
            respond(exchange, 503, "{}");
        } else if (!login.equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            respond(exchange, 401, "{\"error\":{\"code\":\"BAD_REQUEST_ERROR\"}}");
        } else if (path.length == 3) {
            String id = "order_" + UUID.randomUUID().toString().substring(0, 14);
            orders.put(id, JsonPath.<Number>read(body, "$.amount").longValue());
            respond(exchange, 200, "{\"id\":\"" + id + "\",\"entity\":\"order\",\"status\":\"created\"}");
        } else if (path[4].equals("payments")) {
            respond(exchange, 200, "{\"entity\":\"collection\",\"items\":[" + String.join(",", payments.values()
                    .stream().filter(payment -> payment.orderId().equals(path[3])).map(Payment::json).toList()) + "]}");
        } else {
            Payment captured = payments.computeIfPresent(path[3], (id, payment) ->
                    new Payment(id, payment.orderId(), payment.amount(), "captured"));
            respond(exchange, 200, captured.json());
        }
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
