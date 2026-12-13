package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

/** Razorpay checkout's signature: HMAC-SHA256 of "order_id|payment_id" with the key secret, hex. */
class RazorpayGatewayTest {

    private static String sign(String body, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void acceptsOnlyTheSignatureForThisOrderAndPayment() throws Exception {
        InvitationProperties properties = new InvitationProperties();
        properties.getRazorpay().setKeyId("rzp_test_x");
        properties.getRazorpay().setKeySecret("s3cret");
        RazorpayGateway gateway = new RazorpayGateway(properties);
        String good = sign("order_1|pay_1", "s3cret");

        assertThat(gateway.validSignature("order_1", "pay_1", good)).isTrue();
        assertThat(gateway.validSignature("order_2", "pay_1", good)).isFalse();
        assertThat(gateway.validSignature("order_1", "pay_1", sign("order_1|pay_1", "other"))).isFalse();
        assertThat(gateway.validSignature("order_1", "pay_1", null)).isFalse();
    }
}
