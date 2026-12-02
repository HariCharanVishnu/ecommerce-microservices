package com.ecommerce.notification_service.controller;

import com.ecommerce.notification_service.config.KafkaTopicConfig;
import com.ecommerce.notification_service.dto.NotificationEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public NotificationController(
            KafkaTemplate<String, String> kafkaTemplate,
            ObjectMapper objectMapper
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    @PostMapping("/test")
    public String sendTestNotification(
            @RequestBody NotificationEvent event
    ) throws JsonProcessingException {

        event.setCreatedAt(LocalDateTime.now());

        String eventJson = objectMapper.writeValueAsString(event);

        kafkaTemplate.send(
                KafkaTopicConfig.NOTIFICATION_TOPIC,
                event.getEventId(),
                eventJson
        );

        return "Notification event published to Kafka";
    }
}