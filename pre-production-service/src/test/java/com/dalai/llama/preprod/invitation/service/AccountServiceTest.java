package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.AccountRelation;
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
        mocked.instance().requestCode(new RequestCodeRequest(" Priya@Example.com ", "+91 98765 43210", "Priya", AccountRelation.BRIDE));

        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(mocked.dependency(InviteMailer.class)).sendLoginCode(eq("priya@example.com"), code.capture(), anyInt());
        assertThat(code.getValue()).matches("\\d{6}");
        ArgumentCaptor<InviteOtp> saved = ArgumentCaptor.forClass(InviteOtp.class);
        verify(otps).save(saved.capture());
        assertThat(saved.getValue().getCodeHash()).isEqualTo(InviteTokens.sha256("priya@example.com:" + code.getValue()));
        verify(accounts).save(org.mockito.ArgumentMatchers.argThat(a -> a.getPhone().equals("+919876543210") && a.getRelation() == AccountRelation.BRIDE));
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
        assertThatThrownBy(() -> mocked.instance().requestCode(new RequestCodeRequest("priya@example.com", "9876543210", null, null)))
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

    // ---- the creator app's own calls (Keycloak token, no studio session) ----

    @Test
    void linkingACoupleInTheAppOpensNoSessionAndKeepsTheEmailProofRule() {
        when(accounts.findByKeycloakUserId(KC_USER)).thenReturn(Optional.empty());
        InviteAccount waiting = existing();
        when(accounts.findByEmailIgnoreCase("raina@example.com")).thenReturn(Optional.of(waiting));
        assertThatThrownBy(() -> mocked.instance().linkCoupleAccount(couple(false), null)).hasMessageContaining("Enter the code");
        assertThat(waiting.getKeycloakUserId()).isNull();

        assertThat(mocked.instance().linkCoupleAccount(couple(true), null).id()).isEqualTo(waiting.getId());
        assertThat(waiting.getKeycloakUserId()).isEqualTo(KC_USER);
        org.mockito.Mockito.verifyNoInteractions(mocked.dependency(InviteSessionRepository.class));
    }

    @Test
    void aCoupleWhoHasNotLinkedYetIsToldSo() {
        when(accounts.findByKeycloakUserId(KC_USER)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> mocked.instance().requireLinkedCouple(KC_USER))
                .isInstanceOfSatisfying(com.dalai.llama.preprod.invitation.exception.InvitationException.class,
                        e -> assertThat(e.getCode()).isEqualTo("NOT_LINKED"));
        InviteAccount linked = existing();
        when(accounts.findByKeycloakUserId(KC_USER)).thenReturn(Optional.of(linked));
        assertThat(mocked.instance().requireLinkedCouple(KC_USER)).isSameAs(linked);
    }

    @Test
    void aCreatorsStudioAccountIsMadeOnceAndOrdinaryCallsDoNotWriteIt() {
        UUID creator = UUID.randomUUID();
        when(accounts.findByCreatorUserId(creator)).thenReturn(Optional.empty());
        InviteAccount made = mocked.instance().creatorAccount(creator, " Asha Rao ");
        assertThat(made.getCreatorUserId()).isEqualTo(creator);
        assertThat(made.getEmail()).isEqualTo("creator-" + creator + "@creators.dalaillama.in");
        assertThat(made.getName()).isEqualTo("Asha Rao");
        verify(accounts).save(made);

        when(accounts.findByCreatorUserId(creator)).thenReturn(Optional.of(made));
        assertThat(mocked.instance().creatorAccount(creator, "Asha Rao")).isSameAs(made);
        assertThat(mocked.instance().creatorAccount(creator, null)).isSameAs(made);
        verify(accounts, org.mockito.Mockito.times(1)).save(any());
        org.mockito.Mockito.verifyNoInteractions(mocked.dependency(InviteSessionRepository.class));
    }

    @Test
    void anAccountAlreadyTiedToAnotherLoginIsNeverTaken() {
        InviteAccount account = existing();
        account.setKeycloakUserId(UUID.randomUUID());
        when(accounts.findByKeycloakUserId(KC_USER)).thenReturn(Optional.empty());
        when(accounts.findByEmailIgnoreCase("raina@example.com")).thenReturn(Optional.of(account));
        assertThatThrownBy(() -> mocked.instance().coupleSession(couple(true), null)).hasMessageContaining("another account");
    }

    // ---- guests: try, pay and publish first, sign in after ----

    @Test
    void aGuestGetsAPlaceholderAccountAndASession() {
        SessionView session = mocked.instance().guestSession();
        assertThat(session.token()).hasSizeGreaterThan(30);
        verify(accounts, org.mockito.Mockito.atLeastOnce()).save(org.mockito.ArgumentMatchers.argThat(a ->
                a.isGuest() && a.getEmail().startsWith("guest-") && a.getEmail().endsWith("@guests.dalaillama.in")));
    }

    private InviteAccount signingInAs(String guestToken, boolean guest) {
        InviteOtp otp = new InviteOtp();
        otp.setCodeHash(InviteTokens.sha256("priya@example.com:123456"));
        otp.setExpiresAt(NOW.plusMinutes(5));
        when(otps.findFirstByEmailIgnoreCaseAndConsumedAtIsNullOrderByCreatedAtDesc("priya@example.com")).thenReturn(Optional.of(otp));
        InviteAccount account = new InviteAccount();
        account.setId(UUID.randomUUID());
        account.setEmail("priya@example.com");
        when(accounts.findByEmailIgnoreCase("priya@example.com")).thenReturn(Optional.of(account));
        InviteAccount visitor = new InviteAccount();
        visitor.setId(UUID.randomUUID());
        visitor.setGuest(guest);
        visitor.setPhone("+919876543210");
        when(accounts.findById(visitor.getId())).thenReturn(Optional.of(visitor));
        com.dalai.llama.preprod.invitation.domain.entity.InviteSession s = new com.dalai.llama.preprod.invitation.domain.entity.InviteSession();
        s.setAccountId(visitor.getId());
        s.setExpiresAt(NOW.plusDays(1));
        when(mocked.dependency(InviteSessionRepository.class).findById(InviteTokens.sha256(guestToken))).thenReturn(Optional.of(s));
        return visitor;
    }

    @Test
    void signingInAfterPayingMovesTheGuestsCardsPaymentsAndWallet() {
        InviteAccount guest = signingInAs("guest-token", true);
        SessionView session = mocked.instance().verify(new VerifyCodeRequest("priya@example.com", "123456"), "guest-token");

        UUID to = session.account().id();
        verify(mocked.dependency(com.dalai.llama.preprod.invitation.repository.InvitationRepository.class)).moveAccount(guest.getId(), to);
        verify(mocked.dependency(com.dalai.llama.preprod.invitation.repository.InvitationMemberRepository.class)).moveAccount(guest.getId(), to);
        verify(mocked.dependency(com.dalai.llama.preprod.invitation.repository.InvitePaymentRepository.class)).moveAccount(guest.getId(), to);
        verify(mocked.dependency(com.dalai.llama.preprod.invitation.repository.WalletEntryRepository.class)).moveAccount(guest.getId(), to);
        verify(accounts).delete(guest);
        assertThat(session.account().guest()).isFalse();
        assertThat(session.account().phone()).isEqualTo("+919876543210");
    }

    @Test
    void anotherSignedInAccountsSessionIsNeverMerged() {
        signingInAs("their-token", false);
        mocked.instance().verify(new VerifyCodeRequest("priya@example.com", "123456"), "their-token");
        verify(mocked.dependency(com.dalai.llama.preprod.invitation.repository.InvitationRepository.class), org.mockito.Mockito.never())
                .moveAccount(any(), any());
        verify(accounts, org.mockito.Mockito.never()).delete(any());
    }

    // ---- after paying: register with a password, or sign in with one ----

    private InviteAccount guestBehind(String token) {
        InviteAccount guest = new InviteAccount();
        guest.setId(UUID.randomUUID());
        guest.setGuest(true);
        guest.setEmail("guest-x@guests.dalaillama.in");
        when(accounts.findById(guest.getId())).thenReturn(Optional.of(guest));
        com.dalai.llama.preprod.invitation.domain.entity.InviteSession s = new com.dalai.llama.preprod.invitation.domain.entity.InviteSession();
        s.setAccountId(guest.getId());
        s.setExpiresAt(NOW.plusDays(1));
        when(mocked.dependency(InviteSessionRepository.class).findById(InviteTokens.sha256(token))).thenReturn(Optional.of(s));
        return guest;
    }

    @Test
    void aGuestWhoPaidRegistersOnTheSpotAndKeepsTheirCards() {
        InviteAccount guest = guestBehind("guest-token");
        when(accounts.findByEmailIgnoreCase("riya@example.com")).thenReturn(Optional.empty());

        SessionView session = mocked.instance().register("guest-token",
                new com.dalai.llama.preprod.invitation.dto.AuthDtos.RegisterRequest(" Riya@Example.com ", "shaadi-2027", "+91 90000 00001", "Riya", AccountRelation.GROOM));

        assertThat(session.account().id()).isEqualTo(guest.getId()); // same account: cards stay put
        assertThat(session.account().guest()).isFalse();
        assertThat(guest.getEmail()).isEqualTo("riya@example.com");
        assertThat(guest.getPasswordHash()).isNotBlank().doesNotContain("shaadi-2027");
        assertThat(guest.getPhone()).isEqualTo("+919000000001");
        assertThat(session.account().relation()).isEqualTo(AccountRelation.GROOM);
        verify(mocked.dependency(com.dalai.llama.preprod.invitation.repository.InvitationRepository.class), org.mockito.Mockito.never())
                .moveAccount(any(), any());
    }

    @Test
    void anEmailInUseCannotBeTakenByRegistering() {
        guestBehind("guest-token");
        InviteAccount riya = new InviteAccount();
        riya.setPasswordHash("bcrypt-hash");
        when(accounts.findByEmailIgnoreCase("riya@example.com")).thenReturn(Optional.of(riya));
        assertThatThrownBy(() -> mocked.instance().register("guest-token",
                new com.dalai.llama.preprod.invitation.dto.AuthDtos.RegisterRequest("riya@example.com", "shaadi-2027", "9000000001", null, null)))
                .hasMessageContaining("already has an account")
                .extracting("code").isEqualTo("EMAIL_IN_USE");
    }

    @Test
    void anEmailInUseWithNoPasswordIsSentToTheMailedCode() {
        guestBehind("guest-token");
        when(accounts.findByEmailIgnoreCase("riya@example.com")).thenReturn(Optional.of(new InviteAccount()));
        assertThatThrownBy(() -> mocked.instance().register("guest-token",
                new com.dalai.llama.preprod.invitation.dto.AuthDtos.RegisterRequest("riya@example.com", "shaadi-2027", "9000000001", null, null)))
                .extracting("code").isEqualTo("EMAIL_NEEDS_CODE");
    }

    @Test
    void registeringNeedsAGuestStudio() {
        assertThatThrownBy(() -> mocked.instance().register(null,
                new com.dalai.llama.preprod.invitation.dto.AuthDtos.RegisterRequest("riya@example.com", "shaadi-2027", "9000000001", null, null)))
                .hasMessageContaining("Make your invitation first");
    }

    @Test
    void theRightPasswordSignsInAndBringsTheGuestsCards() {
        InviteAccount guest = guestBehind("guest-token");
        InviteAccount riya = new InviteAccount();
        riya.setId(UUID.randomUUID());
        riya.setEmail("riya@example.com");
        riya.setPasswordHash(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode("shaadi-2027"));
        when(accounts.findByEmailIgnoreCase("riya@example.com")).thenReturn(Optional.of(riya));
        var login = new com.dalai.llama.preprod.invitation.dto.AuthDtos.LoginRequest("riya@example.com", "wrong-one");

        assertThatThrownBy(() -> mocked.instance().login(login, "guest-token")).hasMessageContaining("don't match");

        SessionView session = mocked.instance().login(new com.dalai.llama.preprod.invitation.dto.AuthDtos.LoginRequest("riya@example.com", "shaadi-2027"), "guest-token");
        assertThat(session.account().id()).isEqualTo(riya.getId());
        verify(mocked.dependency(com.dalai.llama.preprod.invitation.repository.InvitationRepository.class)).moveAccount(guest.getId(), riya.getId());
        verify(mocked.dependency(LoginLimiter.class), org.mockito.Mockito.times(2)).admit("riya@example.com");
    }

    @Test
    void anAccountWithNoPasswordNeverSignsInWithOne() {
        InviteAccount codeOnly = new InviteAccount();
        codeOnly.setEmail("riya@example.com");
        when(accounts.findByEmailIgnoreCase("riya@example.com")).thenReturn(Optional.of(codeOnly));
        assertThatThrownBy(() -> mocked.instance().login(
                new com.dalai.llama.preprod.invitation.dto.AuthDtos.LoginRequest("riya@example.com", "anything"), null))
                .hasMessageContaining("No password?");
    }
}
