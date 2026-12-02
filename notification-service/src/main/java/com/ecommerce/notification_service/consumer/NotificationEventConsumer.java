package com.ecommerce.notification_service.consumer;

import com.ecommerce.notification_service.config.KafkaTopicConfig;
import com.ecommerce.notification_service.service.NotificationService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class NotificationEventConsumer {

    private final NotificationService notificationService;

    public NotificationEventConsumer(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @KafkaListener(
            topics = KafkaTopicConfig.NOTIFICATION_TOPIC,
            groupId = "notification-group"
    )
    public void consumeNotificationEvent(String event) {

        notificationService.processNotification(event);
    }
}