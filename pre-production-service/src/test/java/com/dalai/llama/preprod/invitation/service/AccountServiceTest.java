package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.domain.entity.InviteOtp;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.RequestCodeRequest;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.SessionView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.VerifyCodeRequest;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.repository.InviteOtpRepository;
import com.dalai.llama.preprod.invitation.repository.InviteSessionRepository;
import com.dalai.llama.preprod.invitation.service.AccountService;
import com.dalai.llama.preprod.invitation.service.CoupleIdentity;
import com.dalai.llama.preprod.invitation.service.InviteMailer;
import com.dalai.llama.preprod.invitation.service.InviteTokens;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Sign-in by a code mailed to the couple: the code is mailed, never stored in clear, and a wrong
 * guess counts against the code. */
class AccountServiceTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-13T10:00:00Z");
    private final MockedService<AccountService> mocked = MockedService.of(AccountService.class,
            new InvitationProperties(), new InviteTokens(), Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    private final InviteOtpRepository otps = mocked.dependency(InviteOtpRepository.class);
    private final InviteAccountRepository accounts = mocked.dependency(InviteAccountRepository.class);

    @Test
    void mailsASixDigitCodeAndStoresOnlyItsHash() {
        when(accounts.findByEmailIgnoreCase("priya@example.com")).thenReturn(Optional.empty());
        mocked.instance().requestCode(new RequestCodeRequest(" Priya@Example.com ", "+91 98765 43210", "Priya"));

        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(mocked.dependency(InviteMailer.class)).sendLoginCode(eq("priya@example.com"), code.capture(), anyInt());
        assertThat(code.getValue()).matches("\\d{6}");
        ArgumentCaptor<InviteOtp> saved = ArgumentCaptor.forClass(InviteOtp.class);
        verify(otps).save(saved.capture());
        assertThat(saved.getValue().getCodeHash()).isEqualTo(InviteTokens.sha256("priya@example.com:" + code.getValue()));
        verify(accounts).save(org.mockito.ArgumentMatchers.argThat(a -> a.getPhone().equals("+919876543210")));
    }

    @Test
    void aWrongCodeCountsAnAttemptAndTheRightOneSignsIn() {
        InviteOtp otp = new InviteOtp();
        otp.setCodeHash(InviteTokens.sha256("priya@example.com:123456"));
        otp.setExpiresAt(NOW.plusMinutes(5));
        when(otps.findFirstByEmailIgnoreCaseAndConsumedAtIsNullOrderByCreatedAtDesc("priya@example.com")).thenReturn(Optional.of(otp));
        InviteAccount account = new InviteAccount();
        account.setId(UUID.randomUUID());
        account.setEmail("priya@example.com");
        when(accounts.findByEmailIgnoreCase("priya@example.com")).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> mocked.instance().verify(new VerifyCodeRequest("priya@example.com", "000000")))
                .hasMessageContaining("not right");
        assertThat(otp.getAttempts()).isEqualTo(1);

        SessionView session = mocked.instance().verify(new VerifyCodeRequest("priya@example.com", "123456"));
        assertThat(session.token()).hasSizeGreaterThan(30);
        assertThat(otp.getConsumedAt()).isEqualTo(NOW);
        verify(mocked.dependency(InviteSessionRepository.class)).save(any());
    }

    @Test
    void stopsAfterTooManyCodesInAnHour() {
        when(otps.countByEmailIgnoreCaseAndCreatedAtAfter(eq("priya@example.com"), any())).thenReturn(5L);
        assertThatThrownBy(() -> mocked.instance().requestCode(new RequestCodeRequest("priya@example.com", "9876543210", null)))
                .hasMessageContaining("Too many codes");
    }

    // ---- Keycloak sign-in (creators' realm) ----

    private static final UUID KC_USER = UUID.randomUUID();

    private static CoupleIdentity.Couple couple(boolean verified) {
        return new CoupleIdentity.Couple(KC_USER, "raina@example.com", verified, "Raina Sahu");
    }

    private static InviteAccount existing() {
        InviteAccount account = new InviteAccount();
        account.setId(UUID.randomUUID());
        account.setEmail("raina@example.com");
        return account;
    }

    @Test
    void aFirstKeycloakSignInMakesTheirStudioAccount() {
        when(accounts.findByKeycloakUserId(KC_USER)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoreCase("raina@example.com")).thenReturn(Optional.empty());
        SessionView session = mocked.instance().coupleSession(couple(false), null);
        assertThat(session.token()).isNotBlank();
        verify(accounts).save(org.mockito.ArgumentMatchers.argThat(a ->
                KC_USER.equals(a.getKeycloakUserId()) && a.getEmail().equals("raina@example.com") && "Raina Sahu".equals(a.getName())));
    }

    @Test
    void theirLinkedAccountOpensStraightAway() {
        InviteAccount account = existing();
        account.setKeycloakUserId(KC_USER);
        when(accounts.findByKeycloakUserId(KC_USER)).thenReturn(Optional.of(account));
        assertThat(mocked.instance().coupleSession(couple(false), null).token()).isNotBlank();
    }

    @Test
    void aCardWaitingUnderTheirEmailJoinsWhenKeycloakVerifiedTheEmail() {
        InviteAccount account = existing();
        when(accounts.findByKeycloakUserId(KC_USER)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoreCase("raina@example.com")).thenReturn(Optional.of(account));
        mocked.instance().coupleSession(couple(true), null);
        assertThat(account.getKeycloakUserId()).isEqualTo(KC_USER);
    }

    @Test
    void someoneWhoSignedUpWithAnotherPersonsEmailCannotTakeTheirCard() {
        InviteAccount account = existing();
        when(accounts.findByKeycloakUserId(KC_USER)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoreCase("raina@example.com")).thenReturn(Optional.of(account));
        assertThatThrownBy(() -> mocked.instance().coupleSession(couple(false), null)).hasMessageContaining("Enter the code");
        when(otps.findFirstByEmailIgnoreCaseAndConsumedAtIsNullOrderByCreatedAtDesc("raina@example.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> mocked.instance().coupleSession(couple(false), "123456")).hasMessageContaining("expired");
        assertThat(account.getKeycloakUserId()).isNull();
    }

    @Test
    void theMailedCodeProvesTheEmailAndJoinsTheCard() {
        InviteAccount account = existing();
        when(accounts.findByKeycloakUserId(KC_USER)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoreCase("raina@example.com")).thenReturn(Optional.of(account));
        InviteOtp otp = new InviteOtp();
        otp.setCodeHash(InviteTokens.sha256("raina@example.com:654321"));
        otp.setExpiresAt(NOW.plusMinutes(5));
        when(otps.findFirstByEmailIgnoreCaseAndConsumedAtIsNullOrderByCreatedAtDesc("raina@example.com")).thenReturn(Optional.of(otp));
        mocked.instance().coupleSession(couple(false), "654321");
        assertThat(account.getKeycloakUserId()).isEqualTo(KC_USER);
        assertThat(otp.getConsumedAt()).isNotNull();
    }

    @Test
    void anAccountAlreadyTiedToAnotherLoginIsNeverTaken() {
        InviteAccount account = existing();
        account.setKeycloakUserId(UUID.randomUUID());
        when(accounts.findByKeycloakUserId(KC_USER)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoreCase("raina@example.com")).thenReturn(Optional.of(account));
        assertThatThrownBy(() -> mocked.instance().coupleSession(couple(true), null)).hasMessageContaining("another account");
    }
}
