package com.dalai.llama.preprod.invitation.config;

import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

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
    private int maxPhotos = 30;
    private long maxPhotoBytes = 10L * 1024 * 1024;
    private String mediaPrefix = "invitation-media";
    /** UPI id shown to couples for recharges until a payment gateway is wired. */
    private String upiId = "";
    /** Publishing (the one ₹1,999 price) includes this many portrait packs and videos; more are extras. */
    private int portraitPacksIncluded = 3;
    private int videosIncluded = 1;
    private Map<ChargeAction, Long> pricing = defaultPricing();
    private final Mail mail = new Mail();

    public long priceOf(ChargeAction action) {
        return pricing.getOrDefault(action, defaultPricing().get(action));
    }

    private static Map<ChargeAction, Long> defaultPricing() {
        Map<ChargeAction, Long> p = new EnumMap<>(ChargeAction.class);
        p.put(ChargeAction.PUBLISH, 199_900L); // everything included; designs may add their own price
        p.put(ChargeAction.PORTRAIT_PACK, 14_900L);
        p.put(ChargeAction.VIDEO, 39_900L);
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
