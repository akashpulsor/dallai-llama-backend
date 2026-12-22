package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/** The local stand-in for Razorpay is chosen only under profile e2e; every other run gets the real one. */
class E2eRazorpayGatewayTest {

    private static RazorpayGateway gatewayFor(String... profiles) {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles(profiles);
            context.registerBean(InvitationProperties.class);
            context.register(RazorpayGateway.class, E2eRazorpayGateway.class);
            context.refresh();
            return context.getBean(RazorpayGateway.class);
        }
    }

    @Test
    void productionGetsTheRealGateway() {
        assertThat(gatewayFor()).isExactlyInstanceOf(RazorpayGateway.class);
        assertThat(gatewayFor("prod")).isExactlyInstanceOf(RazorpayGateway.class);
    }

    @Test
    void theE2eProfileGetsTheStandInWhichTakesOnlyItsOwnProof() {
        RazorpayGateway gateway = gatewayFor("e2e");

        assertThat(gateway).isExactlyInstanceOf(E2eRazorpayGateway.class);
        assertThat(gateway.keyId()).isEqualTo(E2eRazorpayGateway.KEY_ID);
        assertThat(gateway.validSignature("order_e2e_1", "pay_1", E2eRazorpayGateway.PROOF)).isTrue();
        assertThat(gateway.validSignature("order_e2e_1", "pay_1", "anything-else")).isFalse();
    }
}
