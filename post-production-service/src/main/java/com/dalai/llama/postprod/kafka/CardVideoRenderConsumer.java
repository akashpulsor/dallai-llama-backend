package com.dalai.llama.postprod.kafka;

import com.dalai.llama.postprod.service.cardvideo.CardVideoRenderer;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** Where an invitation card becomes a video: Chrome and ffmpeg off the request thread, one at a
 * time (one consumer, one partition). Always answers, so the couple never waits on a lost render. */
@Slf4j
@Component
public class CardVideoRenderConsumer {

    private final CardVideoRenderer renderer;
    private final ObjectMapper json;
    private final KafkaTemplate<String, Object> kafka;
    private final String completedTopic;

    public CardVideoRenderConsumer(CardVideoRenderer renderer, ObjectMapper json, KafkaTemplate<String, Object> kafka,
                                   @Value("${post-production.card-video.completed-topic}") String completedTopic) {
        this.renderer = renderer;
        this.json = json;
        this.kafka = kafka;
        this.completedTopic = completedTopic;
    }

    @KafkaListener(topics = "${post-production.card-video.requested-topic}",
            groupId = "${post-production.card-video.requested-group:post-production-service-card-video}")
    public void onMessage(String payload) {
        CardVideoRenderRequestedEvent event;
        try {
            event = json.readValue(payload, CardVideoRenderRequestedEvent.class);
        } catch (Exception ex) {
            log.error("Dropping unparseable card video payload: {}", ex.getMessage());
            return;
        }
        CardVideoRenderCompletedEvent answer;
        try {
            answer = CardVideoRenderCompletedEvent.done(event, renderer.render(event));
        } catch (Exception ex) {
            log.warn("card_video.failed render={} invitation={}", event.renderId(), event.invitationId(), ex);
            answer = CardVideoRenderCompletedEvent.failed(event, "The video couldn't be made this time. Please try again.");
        }
        kafka.send(completedTopic, event.invitationId().toString(), answer);
    }
}
