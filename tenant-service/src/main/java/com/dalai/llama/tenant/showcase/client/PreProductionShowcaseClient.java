package com.dalai.llama.tenant.showcase.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Reads a project's film facts from pre-production-service (mesh-internal). */
@Slf4j
@Component
public class PreProductionShowcaseClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    private final WebClient webClient;

    public PreProductionShowcaseClient(
            WebClient.Builder builder,
            @Value("${services.pre-production.url:http://pre-production-service.apps.svc.cluster.local:8080}") String baseUrl) {
        this.webClient = builder.baseUrl(baseUrl).build();
    }

    /** @throws IllegalArgumentException when the project doesn't exist or isn't this tenant's */
    public ShowcaseSource source(UUID tenantId, UUID projectId) {
        ShowcaseSource source;
        try {
            source = webClient.get()
                    .uri("/api/v1/internal/tenants/{tenantId}/projects/{projectId}/showcase-source", tenantId, projectId)
                    .retrieve()
                    .bodyToMono(ShowcaseSource.class)
                    .block(TIMEOUT);
        } catch (WebClientResponseException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) throw new IllegalArgumentException("No such project in your account");
            log.error("pre-production showcase-source failed: {} {}", e.getStatusCode().value(), e.getResponseBodyAsString());
            throw new UpstreamUnavailableException("Projects are unavailable right now; please try again", e);
        } catch (RuntimeException e) {
            log.error("pre-production showcase-source failed: {}", e.getMessage(), e);
            throw new UpstreamUnavailableException("Projects are unavailable right now; please try again", e);
        }
        if (source == null) throw new UpstreamUnavailableException("Projects are unavailable right now; please try again", null);
        return source;
    }

    /** One version of a project's film, on the profile on its own (pre-production passes it through
     * to post-production, which answers only for a finished version of this tenant's project). */
    public ShowcaseSource versionSource(UUID tenantId, UUID projectId, UUID renderId) {
        try {
            ShowcaseSource source = webClient.get()
                    .uri("/api/v1/internal/tenants/{tenantId}/projects/{projectId}/showcase-source?renderId={renderId}", tenantId, projectId, renderId)
                    .retrieve()
                    .bodyToMono(ShowcaseSource.class)
                    .block(TIMEOUT);
            if (source == null) throw new UpstreamUnavailableException("Projects are unavailable right now; please try again", null);
            return source;
        } catch (WebClientResponseException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) throw new IllegalArgumentException("No such project in your account");
            log.error("pre-production showcase-source (version) failed: {} {}", e.getStatusCode().value(), e.getResponseBodyAsString());
            throw new UpstreamUnavailableException("Projects are unavailable right now; please try again", e);
        }
    }

    /** The film an item or upload shows: the project's film, or one version of it ({@code renderId}). */
    public static ShowcaseSource film(PreProductionShowcaseClient preProduction, UUID tenantId, UUID projectId, UUID renderId) {
        return renderId == null ? preProduction.source(tenantId, projectId) : preProduction.versionSource(tenantId, projectId, renderId);
    }

    /** A version going on (or off) the profile on its own, so post-production keeps it stamped. */
    public void markOnProfile(UUID tenantId, UUID projectId, UUID renderId, boolean onProfile) {
        try {
            webClient.put()
                    .uri("/api/v1/internal/tenants/{tenantId}/projects/{projectId}/films/{renderId}/on-profile?value={value}",
                            tenantId, projectId, renderId, onProfile)
                    .retrieve()
                    .toBodilessEntity()
                    .block(TIMEOUT);
        } catch (WebClientResponseException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) throw new IllegalArgumentException("That version of the film isn't finished");
            throw new UpstreamUnavailableException("Projects are unavailable right now; please try again", e);
        }
    }

    /** A creator's finished films (pre-production {@code showcase-films}), newest projects first. */
    public java.util.List<FilmSummary> films(UUID tenantId) {
        try {
            FilmSummary[] films = webClient.get()
                    .uri("/api/v1/internal/tenants/{tenantId}/showcase-films", tenantId)
                    .retrieve()
                    .bodyToMono(FilmSummary[].class)
                    .block(TIMEOUT.multipliedBy(2));
            return films == null ? java.util.List.of() : java.util.List.of(films);
        } catch (RuntimeException e) {
            log.error("pre-production showcase-films failed: {}", e.getMessage(), e);
            throw new UpstreamUnavailableException("Your films are unavailable right now; please try again", e);
        }
    }

    /** Wire mirror of pre-production's {@code ShowcaseSourceService.FilmSummary}. */
    public record FilmSummary(
            UUID projectId,
            String projectName,
            OffsetDateTime renderedAt,
            BigDecimal durationSeconds,
            Integer width,
            Integer height,
            OffsetDateTime clientLockedAt,
            OffsetDateTime marketingTermsAcceptedAt
    ) {
    }

    /** Wire mirror of pre-production's {@code ShowcaseSourceService.ShowcaseSourceView}. */
    public record ShowcaseSource(
            UUID projectId,
            String projectName,
            String projectStatus,
            boolean filmReady,
            OffsetDateTime renderedAt,
            BigDecimal durationSeconds,
            Integer width,
            Integer height,
            OffsetDateTime clientLockedAt,
            String marketingTermsVersion,
            OffsetDateTime marketingTermsAcceptedAt,
            long shotImages,
            long clientReviewSessions,
            long clientComments,
            long clientApprovals,
            String downloadUrl,
            /* The same film with the Dalaillama mark; every upload from the platform uses only this.
             * Null until post-production has stamped it (about a minute after publishing). */
            String stampedDownloadUrl,
            /* The first shot's frame, presigned for an hour: the poster where YouTube gives none. */
            String posterUrl,
            /* Which version of the film this is, and its name ("Bridal"); null name when unnamed. */
            UUID renderId,
            String versionName
    ) {
        public ShowcaseSource(UUID projectId, String projectName, String projectStatus, boolean filmReady, OffsetDateTime renderedAt,
                              BigDecimal durationSeconds, Integer width, Integer height, OffsetDateTime clientLockedAt,
                              String marketingTermsVersion, OffsetDateTime marketingTermsAcceptedAt, long shotImages,
                              long clientReviewSessions, long clientComments, long clientApprovals, String downloadUrl,
                              String stampedDownloadUrl, String posterUrl) {
            this(projectId, projectName, projectStatus, filmReady, renderedAt, durationSeconds, width, height, clientLockedAt,
                    marketingTermsVersion, marketingTermsAcceptedAt, shotImages, clientReviewSessions, clientComments, clientApprovals,
                    downloadUrl, stampedDownloadUrl, posterUrl, null, null);
        }

        public ShowcaseSource(UUID projectId, String projectName, String projectStatus, boolean filmReady, OffsetDateTime renderedAt,
                              BigDecimal durationSeconds, Integer width, Integer height, OffsetDateTime clientLockedAt,
                              String marketingTermsVersion, OffsetDateTime marketingTermsAcceptedAt, long shotImages,
                              long clientReviewSessions, long clientComments, long clientApprovals, String downloadUrl,
                              String stampedDownloadUrl) {
            this(projectId, projectName, projectStatus, filmReady, renderedAt, durationSeconds, width, height, clientLockedAt,
                    marketingTermsVersion, marketingTermsAcceptedAt, shotImages, clientReviewSessions, clientComments, clientApprovals,
                    downloadUrl, stampedDownloadUrl, null);
        }
    }
}
