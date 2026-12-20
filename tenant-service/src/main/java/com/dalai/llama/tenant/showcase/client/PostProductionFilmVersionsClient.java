package com.dalai.llama.tenant.showcase.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** Asks post-production for a platform film's language versions: the film as made (language null)
 * and the newest dub in each language, each with a short-lived link. */
@Slf4j
@Component
public class PostProductionFilmVersionsClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(8);
    private static final ParameterizedTypeReference<List<FilmVersion>> VERSIONS = new ParameterizedTypeReference<>() { };

    private final WebClient webClient;

    public PostProductionFilmVersionsClient(
            WebClient.Builder builder,
            @Value("${services.post-production.url:http://post-production-service.apps.svc.cluster.local:8080}") String baseUrl) {
        this.webClient = builder.baseUrl(baseUrl).build();
    }

    /** @param language a language code ("hi", "bn"...); null for the film as made */
    public record FilmVersion(String language, String label, UUID renderId, String videoUrl) {
    }

    /** Empty when post-production cannot answer: the profile then plays the film as made, as before. */
    public List<FilmVersion> versions(UUID tenantId, UUID projectId) {
        try {
            List<FilmVersion> versions = webClient.get()
                    .uri("/api/v1/internal/tenants/{tenantId}/projects/{projectId}/film/versions", tenantId, projectId)
                    .retrieve()
                    .bodyToMono(VERSIONS)
                    .block(TIMEOUT);
            return versions == null ? List.of() : versions;
        } catch (RuntimeException ex) {
            log.warn("No film versions from post-production projectId={}: {}", projectId, ex.getMessage());
            return List.of();
        }
    }
}
