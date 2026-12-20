package com.dalai.llama.postprod.kafka;

import com.dalai.llama.postprod.service.dub.FilmDubService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Where language versions are made, one at a time per consumer. A dub voices its lines, rebuilds
 * the film and lip-syncs it -- well over the default poll interval for a long film, so this
 * listener is allowed two hours between polls rather than being thrown out of its group mid-dub. */
@Slf4j
@Component
@RequiredArgsConstructor
public class FilmDubRequestedConsumer {

    private final FilmDubService filmDubService;
    private final ObjectMapper objectMapper;

    @KafkaListener(
            topics = "${post-production.film-dub.requested-topic}",
            groupId = "${post-production.film-dub.requested-consumer-group:post-production-service-film-dub}",
            properties = {"max.poll.interval.ms=7200000", "max.poll.records=1"}
    )
    public void onMessage(String payload) {
        FilmDubRequestedEvent event;
        try {
            event = objectMapper.readValue(payload, FilmDubRequestedEvent.class);
        } catch (Exception ex) {
            log.error("Dropping unparseable film-dub payload: {}", ex.getMessage(), ex);
            return;
        }
        filmDubService.run(event.dubId());
    }
}
