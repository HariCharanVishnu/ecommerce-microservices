package com.ecommerce.order_service.service;

import com.ecommerce.order_service.dto.NotificationEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class NotificationEventPublisher {

    private static final String NOTIFICATION_TOPIC = "notification-events";

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public NotificationEventPublisher(
            KafkaTemplate<String, String> kafkaTemplate,
            ObjectMapper objectMapper
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    public void publish(NotificationEvent event) {

        try {
            event.setCreatedAt(LocalDateTime.now());

            String eventJson = objectMapper.writeValueAsString(event);

            kafkaTemplate.send(
                    NOTIFICATION_TOPIC,
                    event.getEventId(),
                    eventJson
            );

        } catch (JsonProcessingException exception) {
            throw new RuntimeException(
                    "Failed to serialize notification event",
                    exception
            );
        }
    }
}