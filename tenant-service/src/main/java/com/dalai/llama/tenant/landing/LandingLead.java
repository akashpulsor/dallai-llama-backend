package com.dalai.llama.tenant.landing;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A lead as the landing Worker stored it in KV (field names match its record). {@code link} is
 * the form's "Product idea or reference link"; the Worker's KV record calls it youtubeHandle.
 * Email is optional: a wedding request or a studio "call me" leaves only a WhatsApp number. */
public record LandingLead(
        @Size(max = 80) String id,
        @NotBlank @Size(max = 160) String name,
        @Email @Size(max = 180) String email,
        @Size(max = 80) String phoneNumber,
        @Size(max = 100) String country,
        @Size(max = 220) String link,
        @Size(max = 1400) String message,
        @Size(max = 200) String selectedPackage,
        @Size(max = 500) String referer,
        @Size(max = 40) String createdAt) {
}
