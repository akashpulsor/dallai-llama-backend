package com.dalai.llama.tenant.landing;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The webhook is public, so every guard must refuse before a lead is mailed; only a correct
 * secret inside the timestamp window reaches the notifier. */
class LandingLeadWebhookControllerTest {

    private static final String SECRET = "landing-test-secret";
    private static final Instant NOW = Instant.parse("2026-12-08T10:00:00Z");
    private static final String LEAD = """
            {"id":"lead-1","name":"Riya Shah","email":"riya@brand.in","phoneNumber":"+91 98765 43210",
             "country":"India","link":"https://brand.in/serum","message":"Reels ad for our serum"}""";

    private final LandingLeadNotifier notifier = mock(LandingLeadNotifier.class);

    private MockMvc mvc(String configuredSecret) {
        LandingLeadProperties props = new LandingLeadProperties(configuredSecret, "owner@example.com", 300);
        return MockMvcBuilders.standaloneSetup(
                new LandingLeadWebhookController(props, notifier, Clock.fixed(NOW, ZoneOffset.UTC))).build();
    }

    private ResultActions call(MockMvc mvc, String secret, long timestamp, String body) throws Exception {
        var request = post(LandingLeadWebhookController.PATH).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Webhook-Timestamp", String.valueOf(timestamp));
        if (secret != null) request.header("X-Webhook-Secret", secret);
        return mvc.perform(request);
    }

    @Test
    void validCallIsAcceptedAndMailed() throws Exception {
        call(mvc(SECRET), SECRET, NOW.getEpochSecond(), LEAD).andExpect(status().isAccepted());
        verify(notifier).notify(argThat(lead -> lead.name().equals("Riya Shah") && lead.link().equals("https://brand.in/serum")));
    }

    @Test
    void refusesEverythingWhenNoSecretIsConfigured() throws Exception {
        call(mvc(""), SECRET, NOW.getEpochSecond(), LEAD).andExpect(status().isServiceUnavailable());
        call(mvc(null), SECRET, NOW.getEpochSecond(), LEAD).andExpect(status().isServiceUnavailable());
        verify(notifier, never()).notify(any());
    }

    @Test
    void wrongOrMissingSecretIsUnauthorized() throws Exception {
        call(mvc(SECRET), "wrong", NOW.getEpochSecond(), LEAD).andExpect(status().isUnauthorized());
        call(mvc(SECRET), null, NOW.getEpochSecond(), LEAD).andExpect(status().isUnauthorized());
        verify(notifier, never()).notify(any());
    }

    @Test
    void staleTimestampIsUnauthorized() throws Exception {
        call(mvc(SECRET), SECRET, NOW.getEpochSecond() - 301, LEAD).andExpect(status().isUnauthorized());
        verify(notifier, never()).notify(any());
    }

    @Test
    void leadWithoutAValidEmailIsRejected() throws Exception {
        call(mvc(SECRET), SECRET, NOW.getEpochSecond(), "{\"name\":\"Riya\",\"email\":\"not-an-email\"}")
                .andExpect(status().isBadRequest());
        verify(notifier, never()).notify(any());
    }
}
