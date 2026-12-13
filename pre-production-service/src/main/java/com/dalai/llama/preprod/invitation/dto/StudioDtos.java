package com.dalai.llama.preprod.invitation.dto;

import com.dalai.llama.preprod.invitation.domain.JobStatus;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.TemplateStatus;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Templates, AI portraits and invitation videos. */
public final class StudioDtos {
    private StudioDtos() {}

    public record TemplateView(String code, TemplateKind kind, String name, String mood, String description,
                               long pricePaise, boolean byCreator, TemplateStatus status, JsonNode spec) {}

    public record CreatorTemplateRequest(
            @NotBlank @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$") @Size(max = 50) String code,
            @NotNull TemplateKind kind,
            @NotBlank @Size(max = 80) String name,
            @Size(max = 80) String mood,
            @Size(max = 500) String description,
            @Min(0) @Max(500_000) long pricePaise,
            @NotNull JsonNode spec) {}

    public record ReviewRequest(boolean approve, @Size(max = 300) String note) {}

    public record PortraitRequest(
            @NotBlank String styleCode,
            @NotEmpty @Size(max = 2) List<UUID> mediaIds,
            @AssertTrue(message = "must confirm the faces are yours or you have their consent") boolean consent,
            @NotBlank @Size(max = 100) String idempotencyKey) {}

    public record PortraitJobView(UUID id, String styleCode, JobStatus status, List<InvitationDtos.MediaView> outputs,
                                  String error, OffsetDateTime createdAt, OffsetDateTime finishedAt) {}

    public record VideoRequest(@NotBlank String templateCode, @NotBlank @Size(max = 100) String idempotencyKey) {}

    public record VideoJobView(UUID id, String templateCode, JobStatus status, InvitationDtos.MediaView output,
                               String error, OffsetDateTime createdAt, OffsetDateTime finishedAt) {}
}
