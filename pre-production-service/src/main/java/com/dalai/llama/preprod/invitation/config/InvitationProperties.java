package com.dalai.llama.preprod.invitation.config;

import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/** Everything tunable about the invitation studio. Prices are in paise. */
@Getter
@Setter
@ConfigurationProperties(prefix = "invitation")
public class InvitationProperties {

    /** Where a published invitation lives; the handle is appended. */
    private String publicBaseUrl = "https://dalaillama.in/w/";
    /** Platform tenant whose llm-gateway wallet pays for AI portraits (couples are not tenants). */
    private UUID aiTenantId;
    /** Testing only (env INVITATION_FREE_TESTING): every card checkout is paid at once with no Razorpay,
     * so each plan and button can be tried. Wallet top-ups stay refused. Turn it off to take money again. */
    private boolean freeTesting;
    private String portraitModel = "gemini-3.1-flash-image";
    private int portraitsPerPack = 4;
    private int otpTtlMinutes = 10;
    private int otpMaxPerHour = 5;
    private int otpMaxAttempts = 5;
    private int sessionDays = 30;
    /** A published link stays live until the last event plus this many days. */
    private int liveDaysAfterLastEvent = 60;
    private int extendDays = 180;
    private int maxPhotos = 10;
    private long maxPhotoBytes = 10L * 1024 * 1024;
    private String mediaPrefix = "invitation-media";
    /** UPI id shown to couples for recharges until a payment gateway is wired. */
    private String upiId = "";
    private Map<ChargeAction, Long> pricing = defaultPricing();
    /** The plans after the launch price: GUESTS ₹1,999, VIDEO ₹2,499, VIDEO_MUSIC ₹2,999 (LINK, no longer sold, ₹2,500).
     * A design may add its own price. */
    private Map<CardPlan, Long> planPrices = new EnumMap<>(Map.of(CardPlan.LINK, 250_000L, CardPlan.GUESTS, 199_900L,
            CardPlan.VIDEO, 249_900L, CardPlan.VIDEO_MUSIC, 299_900L));
    /** The launch price, charged until introEndsAt (end of 14 Jan 2027, IST); then planPrices. A real rise, not a fake "was" price:
     * card + guest management ₹1,499, card video with their own song ₹1,999, card video with an AI song ₹2,499. */
    private Map<CardPlan, Long> introPrices = new EnumMap<>(Map.of(CardPlan.LINK, 199_900L, CardPlan.GUESTS, 149_900L,
            CardPlan.VIDEO, 199_900L, CardPlan.VIDEO_MUSIC, 249_900L));
    private Instant introEndsAt = Instant.parse("2027-01-14T18:30:00Z");
    /** An invitation video made by our team, bought with the card (no longer offered in the studio). */
    private long videoWithCardPaise = 150_000L;
    /** Hours our team has to make a video bought with the card. */
    private int videoHours = 24;
    /** How many times a paid card video can be made again after editing. */
    private int cardVideoRenders = 5;
    /** The page post-production records, and the editor shows; the token is appended. */
    private String cardVideoPageUrl = "https://dalaillama.in/w/_render?t=";
    private int cardVideoTokenHours = 6;
    /** The AI song model (llm-gateway, paid by aiTenantId) for the VIDEO_MUSIC plan. */
    private String musicModel = "elevenlabs/music-v1";
    /** How long an AI song is, and how many a card on VIDEO_MUSIC can have made. */
    private int songSeconds = 60;
    private int songsPerCard = 5;
    /** Who makes the videos: told about each one to make. Blank = logged only. */
    private String opsEmail = "";
    /** Smallest wallet top-up (one portrait pack). */
    private long minTopUpPaise = 14_900L;
    private final Mail mail = new Mail();
    private final Razorpay razorpay = new Razorpay();

    public long priceOf(ChargeAction action) {
        return pricing.getOrDefault(action, defaultPricing().get(action));
    }

    public boolean introOn(Instant now) {
        return introEndsAt != null && now.isBefore(introEndsAt);
    }

    /** What the card costs at this moment: the launch price until introEndsAt, then the regular price. */
    public long priceOf(CardPlan plan, Instant now) {
        return introOn(now) ? introPrices.get(plan) : planPrices.get(plan);
    }

    /** Moving a card from {@code from} (FREE, or a paid plan) up to {@code to}: what's left to pay. A LINK card
     * (paid when the card alone cost what card + guests costs now) counts as GUESTS. */
    public long upgradePrice(CardPlan from, CardPlan to, Instant now) {
        long credit = switch (from) {
            case FREE -> 0L;
            case LINK -> priceOf(CardPlan.GUESTS, now);
            default -> priceOf(from, now);
        };
        return priceOf(to, now) - credit;
    }

    public long regularPriceOf(CardPlan plan) {
        return planPrices.get(plan);
    }

    /** Same live account as billing-service (secret dalai-backend-razorpay). Blank = payments off. */
    @Getter
    @Setter
    public static class Razorpay {
        private String keyId = "";
        private String keySecret = "";
        private String baseUrl = "https://api.razorpay.com/v1";
    }

    private static Map<ChargeAction, Long> defaultPricing() {
        Map<ChargeAction, Long> p = new EnumMap<>(ChargeAction.class);
        p.put(ChargeAction.PUBLISH, 199_900L); // legacy wallet publish price; the card is now paid via planPrices
        p.put(ChargeAction.PORTRAIT_PACK, 14_900L); // each AI image pack, paid from the wallet
        p.put(ChargeAction.VIDEO, 150_000L); // an invitation video ordered later, from the wallet: same as with the card
        p.put(ChargeAction.EXTEND, 19_900L);
        p.put(ChargeAction.HD_DOWNLOAD, 0L);
        return p;
    }

    @Getter
    @Setter
    public static class Mail {
        /** Blank host = codes are logged instead of mailed (local development only). */
        private String host = "";
        private int port = 587;
        private String username = "";
        private String password = "";
        private String from = "invites@dalaillama.in";
        private String fromName = "Dalai Llama Invitations";
    }
}
