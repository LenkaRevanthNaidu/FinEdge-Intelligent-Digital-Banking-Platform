package com.finedge.payment.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.finedge.common.error.ApiException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** The only class that calls Razorpay. Amounts are whole paise there: 150050 means 1500.50 rupees. */
@Component
class RazorpayClient {

    static final String CURRENCY = "INR";

    private static final Logger log = LoggerFactory.getLogger(RazorpayClient.class);

    record Payment(String id, @JsonProperty("order_id") String orderId, long amount, String currency,
                   String status) {
    }

    private record CreatedOrder(String id) {
    }

    private record PaymentList(List<Payment> items) {
    }

    private final RestClient http;

    RazorpayClient(RestClient.Builder builder, RazorpayProperties properties) {
        // Without timeouts, a slow Razorpay would hold our request threads until none are left.
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        requests.setReadTimeout(Duration.ofSeconds(10));
        this.http = builder.requestFactory(requests).baseUrl(properties.baseUrl().toString())
                .defaultHeaders(headers -> headers.setBasicAuth(properties.keyId(), properties.keySecret())).build();
    }

    /** Returns the id of the new order at Razorpay. */
    String createOrder(long paise, String receipt) {
        return call(() -> http.post().uri("/v1/orders")
                .body(Map.of("amount", paise, "currency", CURRENCY, "receipt", receipt))
                .retrieve().body(CreatedOrder.class)).id();
    }

    /** Every attempt to pay this order, failed ones included. */
    List<Payment> paymentsOf(String razorpayOrderId) {
        return call(() -> http.get().uri("/v1/orders/{id}/payments", razorpayOrderId)
                .retrieve().body(PaymentList.class)).items();
    }

    /** Collects a payment that the customer's bank has only reserved so far. */
    Payment capture(Payment payment) {
        return call(() -> http.post().uri("/v1/payments/{id}/capture", payment.id())
                .body(Map.of("amount", payment.amount(), "currency", payment.currency()))
                .retrieve().body(Payment.class));
    }

    private static <T> T call(Supplier<T> request) {
        try {
            T answer = request.get();
            if (answer != null) {
                return answer;
            }
            log.warn("Razorpay sent an empty answer");
        } catch (RestClientException ex) {
            log.warn("Razorpay request failed: {}", ex.getMessage());   // 401 here means wrong keys
        }
        throw new ApiException(HttpStatus.BAD_GATEWAY, "PAYMENT_PROVIDER_UNAVAILABLE",
                "Razorpay did not answer as expected. Try again in a moment.");
    }
}
