package com.gullygroom.operations;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@Component
class RazorpayGateway {

    @Value("${RAZORPAY_MODE:test}")
    String mode = "test";

    @Value("${RAZORPAY_KEY_ID:}")
    String key;

    @Value("${RAZORPAY_KEY_SECRET:}")
    String secret;

    @Value("${RAZORPAY_WEBHOOK_SECRET:}")
    String hook;

    boolean configuredMode() {
        return key != null && (("test".equals(mode) && key.startsWith("rzp_test_")) ||
            ("live".equals(mode) && key.startsWith("rzp_live_")));
    }

    static boolean valid(String secret, byte[] bytes, String signature) {
        if (
            secret == null || secret.isBlank() || signature == null || !signature.matches("[a-fA-F0-9]{64}")
        ) return false;
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return MessageDigest.isEqual(mac.doFinal(bytes), HexFormat.of().parseHex(signature));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    RestClient client() {
        if (!configuredMode() || secret == null || secret.isBlank()) throw new ResponseStatusException(
            HttpStatus.SERVICE_UNAVAILABLE,
            "Payments are unavailable"
        );
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        return RestClient.builder()
            .requestFactory(factory)
            .baseUrl("https://api.razorpay.com/v1")
            .defaultHeaders(headers -> headers.setBasicAuth(key, secret))
            .build();
    }

    RestClient clientV2() {
        if (!configuredMode() || secret == null || secret.isBlank()) throw new ResponseStatusException(
            HttpStatus.SERVICE_UNAVAILABLE, "Payments are unavailable");
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(5000);
        return RestClient.builder().requestFactory(factory).baseUrl("https://api.razorpay.com/v2")
            .defaultHeaders(headers -> headers.setBasicAuth(key,secret)).build();
    }

    Map<?, ?> create(UUID id, int amount) {
        return client()
            .post()
            .uri("/orders")
            .body(Map.of("amount", amount, "currency", "INR", "receipt", id.toString()))
            .retrieve()
            .body(Map.class);
    }

    Map<?, ?> refund(String payment, int amount) {
        return client()
            .post()
            .uri("/payments/{payment}/refund", payment)
            .header(
                "X-Refund-Idempotency",
                UUID.nameUUIDFromBytes(payment.getBytes(StandardCharsets.UTF_8)).toString()
            )
            .body(Map.of("amount", amount))
            .retrieve()
            .body(Map.class);
    }

    Map<?, ?> fetch(String pid) {
        return client().get().uri("/payments/{pid}", pid).retrieve().body(Map.class);
    }

    List<?> payments(String order) {
        return (List<?>) client()
            .get()
            .uri("/orders/{id}/payments", order)
            .retrieve()
            .body(Map.class)
            .get("items");
    }

    Map<?,?> dispute(String id) {
        return client().get().uri("/disputes/{id}",id).retrieve().body(Map.class);
    }

    Map<?,?> linkedAccount(String id) {
        return clientV2().get().uri("/accounts/{id}",id).retrieve().body(Map.class);
    }

    Map<?,?> contestDispute(String id,Map<String,Object> body) {
        return client().patch().uri("/disputes/{id}/contest",id).body(body).retrieve().body(Map.class);
    }

    Map<?,?> acceptDispute(String id) {
        return client().post().uri("/disputes/{id}/accept",id).retrieve().body(Map.class);
    }

    List<?> transfers(String payment) {
        Map<?,?> response=client().get().uri("/payments/{id}/transfers",payment).retrieve().body(Map.class);
        return response!=null && response.get("items") instanceof List<?> items?items:List.of();
    }

    Object transferFromPayment(String payment,String linkedAccount,int amount) {
        return client().post().uri("/payments/{id}/transfers",payment)
            .body(Map.of("transfers",List.of(Map.of("account",linkedAccount,"amount",amount,"currency","INR","on_hold",false))))
            .retrieve().body(Object.class);
    }
}
