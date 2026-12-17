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
    /** The card's list price, paid directly (no wallet): LINK ₹2,999, GUESTS ₹3,999. A design may add its own price. */
    private Map<CardPlan, Long> planPrices = new EnumMap<>(Map.of(CardPlan.LINK, 299_900L, CardPlan.GUESTS, 399_900L));
    /** A real, dated sale on the card: this much off the list price until saleEndsAt, then the list price.
     * 30% off ₹2,999 is ₹2,099 until the end of 31 Dec 2026 (IST). */
    private int salePercentOff = 30;
    private Instant saleEndsAt = Instant.parse("2026-12-31T18:30:00Z");
    /** Smallest wallet top-up (one portrait pack). */
    private long minTopUpPaise = 14_900L;
    private final Mail mail = new Mail();
    private final Razorpay razorpay = new Razorpay();

    public long priceOf(ChargeAction action) {
        return pricing.getOrDefault(action, defaultPricing().get(action));
    }

    public long listPriceOf(CardPlan plan) {
        return planPrices.get(plan);
    }

    public boolean saleOn(Instant now) {
        return salePercentOff > 0 && saleEndsAt != null && now.isBefore(saleEndsAt);
    }

    /** What the card costs at this moment: the list price, less the sale while it runs, in whole rupees (rounded down). */
    public long priceOf(CardPlan plan, Instant now) {
        long list = listPriceOf(plan);
        return saleOn(now) ? list * (100 - salePercentOff) / 100 / 100 * 100 : list;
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
        p.put(ChargeAction.VIDEO, 39_900L); // each AI video, paid from the wallet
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
