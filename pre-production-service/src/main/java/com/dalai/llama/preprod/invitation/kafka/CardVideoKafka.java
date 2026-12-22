package com.dalai.llama.preprod.invitation.kafka;

import com.dalai.llama.preprod.invitation.service.CardVideoService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** The card video's two Kafka hops: the render request to post-production, and its answer. */
public final class CardVideoKafka {
    private CardVideoKafka() {}

    @Configuration
    public static class Topics {
        @Bean
        public NewTopic cardVideoCompletedTopic(@Value("${invitation.card-video.completed-topic}") String topic) {
            return TopicBuilder.name(topic).partitions(1).replicas(1).build();
        }
    }

    /** A failed send leaves the row QUEUED; the couple's "Try again" (or the sweep) asks again. */
    @Slf4j
    @Component
    public static class Publisher {
        private final KafkaTemplate<String, Object> kafka;
        private final String topic;

        public Publisher(KafkaTemplate<String, Object> kafka, @Value("${invitation.card-video.requested-topic}") String topic) {
            this.kafka = kafka;
            this.topic = topic;
        }

        public void publish(CardVideoRenderRequestedEvent event) {
            kafka.send(topic, event.invitationId().toString(), event).whenComplete((r, ex) -> {
                if (ex != null) log.warn("invitation.card_video.publish_failed render={}", event.renderId(), ex);
            });
        }
    }

    @Slf4j
    @Component
    public static class CompletedConsumer {
        private final CardVideoService cardVideos;
        private final ObjectMapper json;

        public CompletedConsumer(CardVideoService cardVideos, ObjectMapper json) {
            this.cardVideos = cardVideos;
            this.json = json;
        }

        @KafkaListener(topics = "${invitation.card-video.completed-topic}",
                groupId = "${invitation.card-video.completed-group:pre-production-service-card-video}")
        public void onMessage(String payload) {
            CardVideoRenderCompletedEvent event;
            try {
                event = json.readValue(payload, CardVideoRenderCompletedEvent.class);
            } catch (Exception ex) {
                log.error("Dropping unparseable card video payload: {}", ex.getMessage());
                return;
            }
            cardVideos.completed(event);
        }
    }
}
