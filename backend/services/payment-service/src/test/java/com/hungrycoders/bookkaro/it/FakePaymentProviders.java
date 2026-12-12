package com.hungrycoders.bookkaro.it;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Minimal fake of the Razorpay and Stripe REST APIs (JDK HTTP server). The gateways make real HTTP calls to it,
 * so request encoding, auth headers and response parsing are covered. Tests change the state to simulate payment.
 */
final class FakePaymentProviders {

    final Map<String, String> razorpayOrderStatus = new ConcurrentHashMap<>();   // orderId -> "created" | "captured"
    final Map<String, String> stripeSessionStatus = new ConcurrentHashMap<>();   // sessionId -> "open" | "paid" | "expired"
    final List<String> refundCalls = new CopyOnWriteArrayList<>();
    final AtomicBoolean loseNextRazorpayResponse = new AtomicBoolean();
    /** Ids are seeded from the clock: test contexts each get their own fake server but share one database. */
    private final AtomicLong ids = new AtomicLong(System.nanoTime());
    private final HttpServer server;

    FakePaymentProviders() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/", this::handle);
        server.start();
    }

    String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String response;
        if (method.equals("POST") && path.equals("/v1/orders")) {
            String id = "order_" + ids.incrementAndGet();
            razorpayOrderStatus.put(id, "created");
            if (loseNextRazorpayResponse.getAndSet(false)) {
                exchange.sendResponseHeaders(503, -1);
                exchange.close();
                return;
            }
            response = "{\"id\":\"" + id + "\",\"status\":\"created\"}";
        } else if (method.equals("GET") && path.matches("/v1/orders/[^/]+/payments")) {
            String orderId = path.split("/")[3];
            response = "captured".equals(razorpayOrderStatus.get(orderId))
                    ? "{\"items\":[{\"id\":\"pay_for_" + orderId + "\",\"status\":\"captured\"}]}"
                    : "{\"items\":[]}";
        } else if (method.equals("POST") && path.matches("/v1/payments/[^/]+/refund")) {
            refundCalls.add("razorpay:" + path.split("/")[3] + ":" + body);
            response = "{\"id\":\"rfnd_" + ids.incrementAndGet() + "\"}";
        } else if (method.equals("POST") && path.equals("/v1/checkout/sessions")) {
            String id = "cs_test_" + ids.incrementAndGet();
            stripeSessionStatus.put(id, "open");
            response = "{\"id\":\"" + id + "\",\"url\":\"https://checkout.stripe.test/" + id + "\"}";
        } else if (method.equals("GET") && path.startsWith("/v1/checkout/sessions/")) {
            String id = path.substring("/v1/checkout/sessions/".length());
            response = sessionJson(id, stripeSessionStatus.getOrDefault(id, "open"));
        } else if (method.equals("POST") && path.equals("/v1/refunds")) {
            refundCalls.add("stripe:" + body);
            response = "{\"id\":\"re_" + ids.incrementAndGet() + "\"}";
        } else {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    static String sessionJson(String id, String state) {
        return switch (state) {
            case "paid" -> "{\"id\":\"" + id + "\",\"status\":\"complete\",\"payment_status\":\"paid\",\"payment_intent\":\"pi_for_" + id + "\"}";
            case "expired" -> "{\"id\":\"" + id + "\",\"status\":\"expired\",\"payment_status\":\"unpaid\",\"payment_intent\":null}";
            default -> "{\"id\":\"" + id + "\",\"status\":\"open\",\"payment_status\":\"unpaid\",\"payment_intent\":null}";
        };
    }
}
