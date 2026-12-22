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
    /** The card, paid directly (no wallet): LINK ₹2,500, GUESTS ₹3,500. A design may add its own price. */
    private Map<CardPlan, Long> planPrices = new EnumMap<>(Map.of(CardPlan.LINK, 250_000L, CardPlan.GUESTS, 350_000L));
    /** The launch price, charged until introEndsAt (end of 31 Dec 2026, IST); then planPrices. A real rise, not a fake "was" price. */
    private Map<CardPlan, Long> introPrices = new EnumMap<>(Map.of(CardPlan.LINK, 199_900L, CardPlan.GUESTS, 299_900L));
    private Instant introEndsAt = Instant.parse("2026-12-31T18:30:00Z");
    /** An invitation video bought with the card, on top of the card's price (₹1,999 + ₹1,500 = ₹3,499). */
    private long videoWithCardPaise = 150_000L;
    /** Hours our team has to make a video bought with the card. */
    private int videoHours = 24;
    /** The card as a video (made in the studio's video editor, recorded by post-production) together
     * with the card itself: card + video ₹2,599, against ₹1,999 for the card alone. */
    private long cardVideoPaise = 259_900L;
    /** The card video for a card already paid for: what's left of card + video (₹2,599 − ₹1,999). */
    private long cardVideoAddOnPaise = 60_000L;
    /** How many times a paid card video can be made again after editing. */
    private int cardVideoRenders = 5;
    /** The page post-production records, and the editor shows; the token is appended. */
    private String cardVideoPageUrl = "https://dalaillama.in/w/_render?t=";
    private int cardVideoTokenHours = 6;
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

    /** The card video's price for a card on this plan: the add-on once the card is paid, else card + video. */
    public long cardVideoPriceFor(CardPlan plan) {
        return plan != null && plan.paid() ? cardVideoAddOnPaise : cardVideoPaise;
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
