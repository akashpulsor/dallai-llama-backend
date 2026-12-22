package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;

/** The three Razorpay calls the studio needs: create an order, check whether it was paid, and
 * verify the signature checkout hands back. Uses the same live account as billing-service. */
@Slf4j
@Component
@org.springframework.context.annotation.Profile("!e2e")
public class RazorpayGateway {

    private final InvitationProperties.Razorpay config;
    private final RestClient http;

    public RazorpayGateway(InvitationProperties properties) {
        this.config = properties.getRazorpay();
        this.http = RestClient.builder().baseUrl(config.getBaseUrl())
                .defaultHeaders(h -> h.setBasicAuth(config.getKeyId(), config.getKeySecret())).build();
    }

    public String keyId() {
        return config.getKeyId();
    }

    /** Returns the Razorpay order id. */
    public String createOrder(long amountPaise, String receipt, Map<String, String> notes) {
        requireConfigured();
        try {
            JsonNode order = http.post().uri("/orders").contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("amount", amountPaise, "currency", "INR", "receipt", receipt, "notes", notes))
                    .retrieve().body(JsonNode.class);
            return order.path("id").asText();
        } catch (RestClientException ex) {
            log.error("razorpay.order.failed receipt={}", receipt, ex);
            throw InvitationException.upstream("Payments are not available right now, please try again in a minute");
        }
    }

    /** The id of a captured payment on this order, if the couple has paid. */
    public Optional<String> capturedPayment(String orderId) {
        requireConfigured();
        try {
            JsonNode list = http.get().uri("/orders/{id}/payments", orderId).retrieve().body(JsonNode.class);
            for (JsonNode p : list.path("items")) {
                if ("captured".equals(p.path("status").asText())) return Optional.of(p.path("id").asText());
            }
            return Optional.empty();
        } catch (RestClientException ex) {
            log.warn("razorpay.order.check_failed order={}", orderId, ex);
            return Optional.empty();
        }
    }

    /** Razorpay checkout's proof of payment: HMAC-SHA256(order_id|payment_id) with the key secret. */
    public boolean validSignature(String orderId, String paymentId, String signature) {
        if (signature == null || paymentId == null) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(config.getKeySecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = HexFormat.of().formatHex(mac.doFinal((orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8)))
                    .getBytes(StandardCharsets.UTF_8);
            return MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            return false;
        }
    }

    private void requireConfigured() {
        if (config.getKeyId().isBlank() || config.getKeySecret().isBlank()) {
            throw InvitationException.upstream("Payments are not set up yet");
        }
    }
}
