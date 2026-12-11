
package com.ecommerce.notification_service.consumer;

import com.ecommerce.notification_service.config.KafkaTopicConfig;
import com.ecommerce.notification_service.service.NotificationService;

import lombok.extern.slf4j.Slf4j;

import org.springframework.kafka.annotation.BackOff;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class NotificationEventConsumer {

    private final NotificationService notificationService;

    public NotificationEventConsumer(
            NotificationService notificationService
    ) {
        this.notificationService = notificationService;
    }

    @RetryableTopic(
            attempts = "4",
            backOff = @BackOff(
                    delay = 5000,
                    multiplier = 2.0,
                    maxDelay = 20000
            ),
            autoCreateTopics = "true"
    )
    @KafkaListener(
            topics = KafkaTopicConfig.NOTIFICATION_TOPIC,
            groupId = "notification-group"
    )
    public void consumeNotificationEvent(String event) {

        log.info("Received notification event: {}", event);

        notificationService.processNotification(event);
    }

    @DltHandler
    public void handleDeadLetter(String event) {

        log.error(
                "Notification event moved to DLT after exhausting retries: {}",
                event
        );
    }
}
