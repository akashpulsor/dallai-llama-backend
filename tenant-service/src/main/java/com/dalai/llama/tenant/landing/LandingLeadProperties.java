package com.dalai.llama.tenant.landing;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Bound from {@code landing-leads.*}. The landing page (a Cloudflare Worker on dalaillama.in)
 * saves each "Send campaign details" lead to KV, then posts it here so it can be mailed: the
 * Worker can't reach Hostinger's SMTP (it sits behind Cloudflare), this service can.
 *
 * @param webhookSecret shared secret the Worker sends in X-Webhook-Secret; blank refuses every call (503)
 * @param notifyTo where each lead is mailed; blank accepts the lead but mails nobody (logged)
 * @param timestampToleranceSeconds how far X-Webhook-Timestamp may drift from now before the call is refused */
@ConfigurationProperties(prefix = "landing-leads")
public record LandingLeadProperties(String webhookSecret, String notifyTo, long timestampToleranceSeconds) {
}
