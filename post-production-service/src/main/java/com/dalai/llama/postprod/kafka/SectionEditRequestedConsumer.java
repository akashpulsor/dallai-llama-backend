package com.dalai.llama.postprod.kafka;

import com.dalai.llama.postprod.service.clip.SectionEditService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Where selected sections are edited, one at a time per consumer -- a Kling edit runs for minutes. */
@Slf4j
@Component
@RequiredArgsConstructor
public class SectionEditRequestedConsumer {

    private final SectionEditService sectionEditService;
    private final ObjectMapper objectMapper;

    @KafkaListener(
            topics = "${post-production.section-edit.requested-topic}",
            groupId = "${post-production.section-edit.requested-consumer-group:post-production-service-section-edit}"
    )
    public void onMessage(String payload) {
        SectionEditRequestedEvent event;
        try {
            event = objectMapper.readValue(payload, SectionEditRequestedEvent.class);
        } catch (Exception ex) {
            log.error("Dropping unparseable section-edit payload: {}", ex.getMessage(), ex);
            return;
        }
        sectionEditService.edit(event.editId());
    }
}
