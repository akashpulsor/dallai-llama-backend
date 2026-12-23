package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.AccountRelation;
import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.domain.entity.InviteOtp;
import com.dalai.llama.preprod.invitation.domain.entity.InviteSession;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.AccountView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.CodeSentView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.LoginRequest;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.RegisterRequest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.RequestCodeRequest;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.SessionView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.VerifyCodeRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InvitationMemberRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.repository.InvitePaymentRepository;
import com.dalai.llama.preprod.invitation.repository.WalletEntryRepository;
import lombok.extern.slf4j.Slf4j;
import com.dalai.llama.preprod.invitation.repository.InviteOtpRepository;
import com.dalai.llama.preprod.invitation.repository.InviteSessionRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Sign-in with a 6-digit code mailed to the couple. Phone is collected for the family's
 * convenience (WhatsApp follow-up) but is not verified: there is no SMS provider. */
@Slf4j
@Service
public class AccountService {

    private final InviteAccountRepository accounts;
    private final InviteOtpRepository otps;
    private final InviteSessionRepository sessions;
    private final InviteMailer mailer;
    private final InviteTokens tokens;
    private final WalletService wallet;
    private final InvitationProperties properties;
    private final Clock clock;
    private final InvitationRepository invitations;
    private final InvitationMemberRepository members;
    private final InvitePaymentRepository payments;
    private final WalletEntryRepository walletEntries;
    private final LoginLimiter loginLimiter;
    private final PasswordEncoder passwords = new BCryptPasswordEncoder();

    public AccountService(InviteAccountRepository accounts, InviteOtpRepository otps, InviteSessionRepository sessions,
                          InviteMailer mailer, InviteTokens tokens, WalletService wallet,
                          InvitationProperties properties, @Qualifier("invitationClock") Clock clock,
                          InvitationRepository invitations, InvitationMemberRepository members,
                          InvitePaymentRepository payments, WalletEntryRepository walletEntries,
                          LoginLimiter loginLimiter) {
        this.loginLimiter = loginLimiter;
        this.invitations = invitations;
        this.members = members;
        this.payments = payments;
        this.walletEntries = walletEntries;
        this.accounts = accounts;
        this.otps = otps;
        this.sessions = sessions;
        this.mailer = mailer;
        this.tokens = tokens;
        this.wallet = wallet;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public CodeSentView requestCode(RequestCodeRequest request) {
        String email = normalizeEmail(request.email());
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (otps.countByEmailIgnoreCaseAndCreatedAtAfter(email, now.minusHours(1)) >= properties.getOtpMaxPerHour()) {
            throw InvitationException.tooMany("Too many codes asked for this email. Try again in an hour.");
        }
        InviteAccount account = accounts.findByEmailIgnoreCase(email).orElseGet(() -> {
            InviteAccount created = new InviteAccount();
            created.setEmail(email);
            created.setCreatedAt(now);
            return created;
        });
        // A creator may have made this account for the couple by email; fill in what they tell us now.
        if (account.getPhone() == null) account.setPhone(request.phone().replace(" ", ""));
        if (account.getName() == null && request.name() != null && !request.name().isBlank()) account.setName(request.name().trim());
        if (request.relation() != null) account.setRelation(request.relation());
        accounts.save(account);
        String code = tokens.loginCode();
        InviteOtp otp = new InviteOtp();
        otp.setEmail(email);
        otp.setCodeHash(InviteTokens.sha256(email + ":" + code));
        otp.setExpiresAt(now.plusMinutes(properties.getOtpTtlMinutes()));
        otp.setCreatedAt(now);
        otps.save(otp);
        mailer.sendLoginCode(email, code, properties.getOtpTtlMinutes());
        return new CodeSentView(email, properties.getOtpTtlMinutes());
    }

    /** noRollbackFor: a wrong code must still count as an attempt. */
    @Transactional(noRollbackFor = InvitationException.class)
    public SessionView verify(VerifyCodeRequest request) {
        return verify(request, null);
    }

    /** Signing in. A guest who made (and maybe paid for) cards before signing in sends their guest
     * session too: their cards, payments and wallet move to the account they signed in as, and the
     * guest account goes. */
    @Transactional(noRollbackFor = InvitationException.class)
    public SessionView verify(VerifyCodeRequest request, String guestSession) {
        String email = normalizeEmail(request.email());
        OffsetDateTime now = OffsetDateTime.now(clock);
        consumeCode(email, request.code(), now);
        InviteAccount account = accounts.findByEmailIgnoreCase(email)
                .orElseThrow(() -> InvitationException.notFound("Account"));
        guestOf(guestSession).ifPresent(guest -> claim(guest, account));
        return openSession(account, now);
    }

    /** A guest who has paid registers on the spot, with no mailed code to wait for: the guest
     * account itself becomes theirs, so their cards and payments stay where they are. Only an
     * email with no account yet: one already in use needs that account's own sign-in, or anyone
     * could type someone else's email and join their cards. */
    @Transactional
    public SessionView register(String guestSession, RegisterRequest r) {
        InviteAccount guest = guestOf(guestSession).orElseThrow(() ->
                InvitationException.unauthorized("Make your invitation first, then save it to your email"));
        String email = normalizeEmail(r.email());
        accounts.findByEmailIgnoreCase(email).ifPresent(existing -> {
            // An account with no password (made from a mailed code, a hand-over or the app) can only
            // sign in with a mailed code, so send them there rather than to a password that never works.
            if (existing.getPasswordHash() == null) {
                throw InvitationException.conflict("EMAIL_NEEDS_CODE", "This email already has an account. We've mailed you a code: enter it to add this card to it.");
            }
            throw InvitationException.conflict("EMAIL_IN_USE", "This email already has an account. Sign in to add this card to it.");
        });
        guest.setGuest(false);
        guest.setEmail(email);
        guest.setPasswordHash(passwords.encode(r.password()));
        guest.setPhone(r.phone().replace(" ", ""));
        if (r.name() != null && !r.name().isBlank()) guest.setName(r.name().trim());
        guest.setRelation(r.relation());
        sessions.deleteByAccount(guest.getId());
        log.info("invitation.guest.registered account={}", guest.getId());
        return openSession(guest, OffsetDateTime.now(clock));
    }

    /** Email and password. A guest signing in sends their guest session too, and their cards join. */
    @Transactional
    public SessionView login(LoginRequest r, String guestSession) {
        String email = normalizeEmail(r.email());
        loginLimiter.admit(email);
        InviteAccount account = accounts.findByEmailIgnoreCase(email)
                .filter(a -> a.getPasswordHash() != null && passwords.matches(r.password(), a.getPasswordHash()))
                .orElseThrow(() -> InvitationException.unauthorized("That email and password don't match. No password? Sign in with a mailed code."));
        guestOf(guestSession).ifPresent(guest -> claim(guest, account));
        return openSession(account, OffsetDateTime.now(clock));
    }

    /** A studio for someone trying it before signing in: a placeholder account and a session. */
    @Transactional
    public SessionView guestSession() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        InviteAccount guest = new InviteAccount();
        guest.setGuest(true);
        guest.setEmail("guest-" + UUID.randomUUID() + "@guests.dalaillama.in");
        guest.setCreatedAt(now);
        accounts.save(guest);
        return openSession(guest, now);
    }

    private Optional<InviteAccount> guestOf(String sessionToken) {
        if (sessionToken == null || sessionToken.isBlank()) return Optional.empty();
        return sessions.findById(InviteTokens.sha256(sessionToken))
                .filter(s -> s.getExpiresAt().isAfter(OffsetDateTime.now(clock)))
                .flatMap(s -> accounts.findById(s.getAccountId()))
                .filter(InviteAccount::isGuest);
    }

    private void claim(InviteAccount guest, InviteAccount account) {
        if (guest.getId().equals(account.getId())) return;
        int cards = invitations.moveAccount(guest.getId(), account.getId());
        members.moveAccount(guest.getId(), account.getId());
        payments.moveAccount(guest.getId(), account.getId());
        walletEntries.moveAccount(guest.getId(), account.getId());
        sessions.deleteByAccount(guest.getId());
        if (account.getName() == null) account.setName(guest.getName());
        if (account.getPhone() == null) account.setPhone(guest.getPhone());
        accounts.delete(accounts.findById(guest.getId()).orElse(guest));
        log.info("invitation.guest.claimed guest={} account={} cards={}", guest.getId(), account.getId(), cards);
    }

    /** A couple signed in with Keycloak gets a studio session for their studio account, tied to
     * their Keycloak user id. An account that already exists under their email (a card a creator
     * handed over, or an earlier email-code sign-in) joins only with proof the email is theirs:
     * Keycloak verified it, or they enter the code we mail to it. Otherwise anyone could sign up
     * with someone else's email and take their card. */
    @Transactional(noRollbackFor = InvitationException.class)
    public SessionView coupleSession(CoupleIdentity.Couple couple, String emailCode) {
        return openSession(linkCouple(couple, emailCode), OffsetDateTime.now(clock));
    }

    /** The couple's studio account for the creator app, which calls the studio with the Keycloak
     * token itself (no studio session). Links it on first use under the same email-proof rule as
     * {@link #coupleSession}; an account already linked is returned as it is. */
    @Transactional(noRollbackFor = InvitationException.class)
    public AccountView linkCoupleAccount(CoupleIdentity.Couple couple, String emailCode) {
        InviteAccount account = linkCouple(couple, emailCode);
        accounts.save(account);
        return view(account);
    }

    /** The account a couple's Keycloak sign-in is linked to; 409 NOT_LINKED until they link it. */
    @Transactional(readOnly = true)
    public InviteAccount requireLinkedCouple(UUID keycloakUserId) {
        return accounts.findByKeycloakUserId(keycloakUserId).orElseThrow(() ->
                InvitationException.conflict("NOT_LINKED", "Open your invitations first"));
    }

    /** The couple's account, linked to their Keycloak user; the caller saves it. */
    private InviteAccount linkCouple(CoupleIdentity.Couple couple, String emailCode) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        Optional<InviteAccount> linked = accounts.findByKeycloakUserId(couple.userId());
        if (linked.isPresent()) return linked.get();
        InviteAccount account = accounts.findByEmailIgnoreCase(couple.email()).map(existing -> {
            if (existing.getKeycloakUserId() != null || existing.getCreatorUserId() != null) {
                throw InvitationException.conflict("EMAIL_IN_USE", "This email belongs to another account");
            }
            if (!couple.emailVerified()) {
                if (emailCode == null || emailCode.isBlank()) {
                    throw InvitationException.conflict("NEEDS_EMAIL_CODE",
                            "There are invitations waiting for " + couple.email() + ". Enter the code we mail you to open them.");
                }
                consumeCode(couple.email(), emailCode, now);
            }
            return existing;
        }).orElseGet(() -> {
            InviteAccount created = new InviteAccount();
            created.setEmail(couple.email());
            created.setCreatedAt(now);
            return created;
        });
        account.setKeycloakUserId(couple.userId());
        if (account.getName() == null && couple.name() != null) account.setName(couple.name());
        return account;
    }

    /** Mails a code to the email on the couple's Keycloak account (to join waiting invitations). */
    @Transactional
    public CodeSentView mailCode(String email) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (otps.countByEmailIgnoreCaseAndCreatedAtAfter(email, now.minusHours(1)) >= properties.getOtpMaxPerHour()) {
            throw InvitationException.tooMany("Too many codes asked for this email. Try again in an hour.");
        }
        String code = tokens.loginCode();
        InviteOtp otp = new InviteOtp();
        otp.setEmail(email);
        otp.setCodeHash(InviteTokens.sha256(email + ":" + code));
        otp.setExpiresAt(now.plusMinutes(properties.getOtpTtlMinutes()));
        otp.setCreatedAt(now);
        otps.save(otp);
        mailer.sendLoginCode(email, code, properties.getOtpTtlMinutes());
        return new CodeSentView(email, properties.getOtpTtlMinutes());
    }

    /** Phone for Razorpay and for creators to reach the couple; Keycloak sign-up doesn't ask for it. */
    @Transactional
    public AccountView updateProfile(UUID accountId, String name, String phone, AccountRelation relation) {
        InviteAccount account = accounts.findById(accountId).orElseThrow(() -> InvitationException.notFound("Account"));
        if (name != null && !name.isBlank()) account.setName(name.trim());
        if (phone != null && !phone.isBlank()) account.setPhone(phone.replace(" ", ""));
        if (relation != null) account.setRelation(relation);
        return view(accounts.save(account));
    }

    /** A creator signed in to the creator app gets a studio session for their own studio account,
     * made on first use. Keyed on the verified JWT subject: neither the client-sent X-Tenant-ID nor
     * an email from the browser is ever trusted to pick an account. */
    @Transactional
    public SessionView creatorSession(UUID creatorUserId, String name) {
        return openSession(creatorAccount(creatorUserId, name), OffsetDateTime.now(clock));
    }

    /** The creator's studio account, made on first use, for the creator app's own calls to the
     * studio with the Keycloak token (no studio session). Same keying as {@link #creatorSession}.
     * Written only when it is new or the name changed, so ordinary reads stay reads. */
    @Transactional
    public InviteAccount creatorAccount(UUID creatorUserId, String name) {
        String trimmed = name == null || name.isBlank() ? null : name.trim();
        Optional<InviteAccount> existing = accounts.findByCreatorUserId(creatorUserId);
        if (existing.isPresent() && (trimmed == null || trimmed.equals(existing.get().getName()))) return existing.get();
        InviteAccount account = existing.orElseGet(() -> {
            InviteAccount created = new InviteAccount();
            created.setCreatorUserId(creatorUserId);
            created.setEmail("creator-" + creatorUserId + "@creators.dalaillama.in");
            created.setCreatedAt(OffsetDateTime.now(clock));
            return created;
        });
        if (trimmed != null) account.setName(trimmed);
        accounts.save(account);
        return account;
    }

    /** A wrong code still counts as an attempt (callers use noRollbackFor). */
    private void consumeCode(String email, String code, OffsetDateTime now) {
        InviteOtp otp = otps.findFirstByEmailIgnoreCaseAndConsumedAtIsNullOrderByCreatedAtDesc(email)
                .filter(o -> o.getExpiresAt().isAfter(now))
                .orElseThrow(() -> InvitationException.unauthorized("The code has expired. Ask for a new one."));
        if (otp.getAttempts() >= properties.getOtpMaxAttempts()) {
            throw InvitationException.tooMany("Too many wrong codes. Ask for a new one.");
        }
        if (!InviteTokens.sameHash(otp.getCodeHash(), InviteTokens.sha256(email + ":" + code))) {
            otp.setAttempts(otp.getAttempts() + 1);
            otps.save(otp);
            throw InvitationException.unauthorized("That code is not right.");
        }
        otp.setConsumedAt(now);
        otps.save(otp);
    }

    private SessionView openSession(InviteAccount account, OffsetDateTime now) {
        account.setLastLoginAt(now);
        accounts.save(account);
        String token = tokens.sessionToken();
        InviteSession session = new InviteSession();
        session.setTokenHash(InviteTokens.sha256(token));
        session.setAccountId(account.getId());
        session.setCreatedAt(now);
        session.setExpiresAt(now.plusDays(properties.getSessionDays()));
        sessions.save(session);
        return new SessionView(token, session.getExpiresAt(), view(account));
    }

    /** The account behind an X-Invite-Session header, or 401. */
    @Transactional(readOnly = true)
    public InviteAccount requireAccount(String sessionToken) {
        if (sessionToken == null || sessionToken.isBlank()) {
            throw InvitationException.unauthorized("Sign in first");
        }
        InviteSession session = sessions.findById(InviteTokens.sha256(sessionToken))
                .filter(s -> s.getExpiresAt().isAfter(OffsetDateTime.now(clock)))
                .orElseThrow(() -> InvitationException.unauthorized("Your sign-in has expired. Sign in again."));
        return accounts.findById(session.getAccountId())
                .orElseThrow(() -> InvitationException.unauthorized("Sign in again"));
    }

    @Transactional
    public void logout(String sessionToken) {
        if (sessionToken != null) sessions.deleteById(InviteTokens.sha256(sessionToken));
    }

    @Transactional(readOnly = true)
    public AccountView view(UUID accountId) {
        return view(accounts.findById(accountId).orElseThrow(() -> InvitationException.notFound("Account")));
    }

    @Transactional(readOnly = true)
    public AccountView view(InviteAccount account) {
        return new AccountView(account.getId(), account.getEmail(), account.getPhone(), account.getName(),
                wallet.balancePaise(account.getId()), account.getCreatorUserId(), account.isGuest(), account.getRelation());
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
