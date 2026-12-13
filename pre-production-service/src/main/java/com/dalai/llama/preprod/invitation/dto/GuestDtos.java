package com.dalai.llama.preprod.invitation.dto;

import com.dalai.llama.preprod.invitation.domain.RsvpAnswer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class GuestDtos {
    private GuestDtos() {}

    public record GroupRequest(@NotBlank @Size(max = 60) String name, Set<UUID> eventIds) {}

    public record GuestRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 20) String phone,
            @Size(max = 254) String email,
            UUID groupId,
            @Min(1) @Max(20) Integer partySize) {}

    public record BulkGuestsRequest(@NotEmpty @Size(max = 1000) List<@Valid GuestRequest> guests) {}

    /** One line per guest: name, phone, group name, party size. Unknown group names are created. */
    public record CsvGuestsRequest(@NotBlank @Size(max = 200_000) String csv) {}

    public record RsvpView(UUID eventId, RsvpAnswer answer, int headcount, String food, String note, OffsetDateTime updatedAt) {}

    /** Returned to the guest's browser so it can remember who answered. */
    public record RsvpResult(String guestToken, RsvpView rsvp) {}

    public record GuestView(UUID id, String name, String phone, String email, UUID groupId, int partySize,
                            String personalUrl, List<RsvpView> rsvps, OffsetDateTime sentAt, OffsetDateTime openedAt) {}

    public record EventRsvpSummary(UUID eventId, String title, long yes, long no, long maybe, long pending, long headcountYes) {}

    /** With a guestToken (personal link) the guest is known. Without one (the shared link forwarded
     * in a WhatsApp group) name and phone are required and the guest is added to the list. */
    public record RsvpRequest(
            @Size(max = 16) String guestToken,
            @Size(max = 120) String name,
            @Size(max = 20) String phone,
            @NotNull UUID eventId,
            @NotNull RsvpAnswer answer,
            @Min(0) @Max(20) Integer headcount,
            @Size(max = 20) String food,
            @Size(max = 300) String note) {}
}
