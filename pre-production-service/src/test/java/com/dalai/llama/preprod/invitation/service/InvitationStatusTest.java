package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class InvitationStatusTest {

    @Test
    void takenDownIsFinal() {
        for (InvitationStatus next : InvitationStatus.values()) {
            assertThat(InvitationStatus.TAKEN_DOWN.canMoveTo(next)).isFalse();
        }
        assertThat(InvitationStatus.DRAFT.canMoveTo(InvitationStatus.PUBLISHED)).isTrue();
        assertThat(InvitationStatus.DRAFT.canMoveTo(InvitationStatus.ENDED)).isFalse();
    }

    @Test
    void aPublishedLinkPastItsExpiryReadsAsEndedWithoutAnyJob() {
        Invitation inv = new Invitation();
        inv.setStatus(InvitationStatus.PUBLISHED);
        OffsetDateTime now = OffsetDateTime.parse("2027-03-01T10:00:00Z");
        inv.setExpiresAt(now.minusMinutes(1));
        assertThat(inv.effectiveStatus(now)).isEqualTo(InvitationStatus.ENDED);
        inv.setExpiresAt(now.plusDays(1));
        assertThat(inv.effectiveStatus(now)).isEqualTo(InvitationStatus.PUBLISHED);
    }
}
