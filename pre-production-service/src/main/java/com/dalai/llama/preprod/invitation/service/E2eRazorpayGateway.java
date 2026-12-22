package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Local end-to-end testing only (profile {@code e2e}, never deployed): Razorpay stands in, so the
 * whole flow -- card, card video, AI extras -- runs on a laptop without paying. Orders are made up,
 * and the proof checkout would hand back is the fixed {@link #PROOF}; everything after that (the
 * payment marked paid, the video queued) is the real code. The website's local dev build sees key
 * {@link #KEY_ID} and confirms straight away instead of opening Razorpay.
 */
@Component
@Profile("e2e")
public class E2eRazorpayGateway extends RazorpayGateway {

    public static final String KEY_ID = "rzp_e2e_local";
    public static final String PROOF = "e2e-paid";

    public E2eRazorpayGateway(InvitationProperties properties) {
        super(properties);
    }

    @Override
    public String keyId() {
        return KEY_ID;
    }

    @Override
    public String createOrder(long amountPaise, String receipt, Map<String, String> notes) {
        return "order_e2e_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
    }

    @Override
    public Optional<String> capturedPayment(String orderId) {
        return Optional.empty();
    }

    @Override
    public boolean validSignature(String orderId, String paymentId, String signature) {
        return PROOF.equals(signature);
    }
}
