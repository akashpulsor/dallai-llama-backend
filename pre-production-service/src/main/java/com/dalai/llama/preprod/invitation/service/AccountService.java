package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.domain.entity.InviteOtp;
import com.dalai.llama.preprod.invitation.domain.entity.InviteSession;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.AccountView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.CodeSentView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.RequestCodeRequest;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.SessionView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.VerifyCodeRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.repository.InviteOtpRepository;
import com.dalai.llama.preprod.invitation.repository.InviteSessionRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Locale;

/** Sign-in with a 6-digit code mailed to the couple. Phone is collected for the family's
 * convenience (WhatsApp follow-up) but is not verified: there is no SMS provider. */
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

    public AccountService(InviteAccountRepository accounts, InviteOtpRepository otps, InviteSessionRepository sessions,
                          InviteMailer mailer, InviteTokens tokens, WalletService wallet,
                          InvitationProperties properties, @Qualifier("invitationClock") Clock clock) {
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
        String email = normalizeEmail(request.email());
        OffsetDateTime now = OffsetDateTime.now(clock);
        InviteOtp otp = otps.findFirstByEmailIgnoreCaseAndConsumedAtIsNullOrderByCreatedAtDesc(email)
                .filter(o -> o.getExpiresAt().isAfter(now))
                .orElseThrow(() -> InvitationException.unauthorized("The code has expired. Ask for a new one."));
        if (otp.getAttempts() >= properties.getOtpMaxAttempts()) {
            throw InvitationException.tooMany("Too many wrong codes. Ask for a new one.");
        }
        if (!InviteTokens.sameHash(otp.getCodeHash(), InviteTokens.sha256(email + ":" + request.code()))) {
            otp.setAttempts(otp.getAttempts() + 1);
            otps.save(otp);
            throw InvitationException.unauthorized("That code is not right.");
        }
        otp.setConsumedAt(now);
        otps.save(otp);
        InviteAccount account = accounts.findByEmailIgnoreCase(email)
                .orElseThrow(() -> InvitationException.notFound("Account"));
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
    public AccountView view(InviteAccount account) {
        return new AccountView(account.getId(), account.getEmail(), account.getPhone(), account.getName(),
                wallet.balancePaise(account.getId()));
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
