package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import com.dalai.llama.preprod.invitation.domain.WalletEntryType;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.domain.entity.WalletEntry;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.repository.WalletEntryRepository;
import com.dalai.llama.preprod.invitation.service.WalletService;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Money: a charge happens once per key, never below zero, and a refund happens once. */
class WalletServiceTest {

    private final MockedService<WalletService> mocked = MockedService.of(WalletService.class,
            new InvitationProperties(), Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    private final WalletService wallet = mocked.instance();
    private final WalletEntryRepository entries = mocked.dependency(WalletEntryRepository.class);
    private final InviteAccountRepository accounts = mocked.dependency(InviteAccountRepository.class);
    private final UUID account = UUID.randomUUID();

    @Test
    void chargesOnceAndRepeatsReturnTheFirstCharge() {
        when(accounts.lockById(account)).thenReturn(Optional.of(new InviteAccount()));
        when(entries.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());
        when(entries.balancePaise(account)).thenReturn(100_000L);
        when(entries.save(any())).thenAnswer(i -> i.getArgument(0));

        WalletEntry charge = wallet.charge(account, ChargeAction.PUBLISH, 49_900, null, "k1", "Publish").orElseThrow();
        assertThat(charge.getAmountPaise()).isEqualTo(-49_900);
        assertThat(charge.getType()).isEqualTo(WalletEntryType.CHARGE);
        assertThat(charge.getIdempotencyKey()).isEqualTo(account + ":k1");

        when(entries.findByIdempotencyKey(account + ":k1")).thenReturn(Optional.of(charge));
        assertThat(wallet.charge(account, ChargeAction.PUBLISH, 49_900, null, "k1", "Publish")).containsSame(charge);
        verify(entries, org.mockito.Mockito.times(1)).save(any());
    }

    @Test
    void refusesWhenTheWalletIsShortAndSaysHowMuchIsNeeded() {
        when(accounts.lockById(account)).thenReturn(Optional.of(new InviteAccount()));
        when(entries.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());
        when(entries.balancePaise(account)).thenReturn(20_000L);

        assertThatThrownBy(() -> wallet.charge(account, ChargeAction.PUBLISH, 49_900, null, "k2", "Publish"))
                .isInstanceOf(InvitationException.class)
                .hasMessageContaining("Rs 499").hasMessageContaining("Rs 200")
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
        verify(entries, never()).save(any());
    }

    @Test
    void freeActionsRecordNothing() {
        when(entries.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());
        assertThat(wallet.charge(account, ChargeAction.HD_DOWNLOAD, 0, null, "k3", "free")).isEmpty();
        verify(entries, never()).save(any());
    }

    @Test
    void refundsGiveTheChargeBackOnlyOnce() {
        WalletEntry charge = new WalletEntry();
        charge.setAccountId(account);
        charge.setAmountPaise(-14_900);
        charge.setAction(ChargeAction.PORTRAIT_PACK);
        UUID chargeId = UUID.randomUUID();
        when(entries.findById(chargeId)).thenReturn(Optional.of(charge));
        when(entries.findByIdempotencyKey("refund:" + chargeId)).thenReturn(Optional.empty());
        when(entries.save(any())).thenAnswer(i -> i.getArgument(0));

        wallet.refund(chargeId, "failed");
        verify(entries).save(org.mockito.ArgumentMatchers.argThat(e -> e.getAmountPaise() == 14_900 && e.getType() == WalletEntryType.REFUND));

        when(entries.findByIdempotencyKey("refund:" + chargeId)).thenReturn(Optional.of(new WalletEntry()));
        wallet.refund(chargeId, "failed again");
        verify(entries, org.mockito.Mockito.times(1)).save(any());
    }
}
