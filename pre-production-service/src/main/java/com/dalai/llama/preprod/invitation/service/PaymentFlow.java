package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InvitePayment;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.InvitationView;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.PaymentResultView;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.PaymentView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** What happens after money lands, outside the payment's own transaction: a paid card is
 * published (its own transaction, so a link taken meanwhile never undoes the payment). Also
 * checks Razorpay every minute for orders whose browser never came back. */
@Slf4j
@Component
public class PaymentFlow {

    private final PaymentService payments;
    private final PublishService publishing;
    private final InvitationService invitationService;
    private final InvitationRepository invitations;

    public PaymentFlow(PaymentService payments, PublishService publishing, InvitationService invitationService,
                       InvitationRepository invitations) {
        this.payments = payments;
        this.publishing = publishing;
        this.invitationService = invitationService;
        this.invitations = invitations;
    }

    public PaymentResultView confirm(UUID accountId, UUID paymentId, String gatewayPaymentId, String signature) {
        return afterPaid(payments.confirm(accountId, paymentId, gatewayPaymentId, signature));
    }

    public PaymentResultView refresh(UUID accountId, UUID paymentId) {
        payments.get(accountId, paymentId); // only the payer may ask
        return afterPaid(payments.refresh(paymentId));
    }

    @Scheduled(fixedDelayString = "${invitation.payment-check-ms:60000}", initialDelayString = "${invitation.payment-check-ms:60000}")
    public void checkUnconfirmed() {
        for (UUID id : payments.unconfirmed()) {
            try {
                afterPaid(payments.refresh(id));
            } catch (RuntimeException ex) {
                log.warn("invitation.payment.check_failed payment={}", id, ex);
            }
        }
    }

    private PaymentResultView afterPaid(PaymentView paid) {
        if (paid.invitationId() == null) return new PaymentResultView(paid, null, null);
        InvitePayment p = payments.require(paid.id());
        Invitation inv = invitations.findById(paid.invitationId()).orElse(null);
        if (inv == null) return new PaymentResultView(paid, null, null);
        String problem = null;
        if (PaymentService.needsPublishing(p, inv)) {
            try {
                return new PaymentResultView(paid, publishing.publishPaid(inv.getId(), p.getHandle()), null);
            } catch (InvitationException ex) {
                problem = ex.getMessage(); // paid; the couple picks another link and publishes for free
                log.info("invitation.payment.publish_later payment={} reason={}", p.getId(), problem);
            }
        }
        InvitationView view = invitationService.view(invitations.findById(inv.getId()).orElse(inv));
        return new PaymentResultView(paid, view, problem);
    }
}
