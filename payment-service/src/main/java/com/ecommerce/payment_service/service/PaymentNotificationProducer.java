
package com.ecommerce.payment_service.service;

import com.ecommerce.payment_service.dto.PaymentFailedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentNotificationProducer {

    private static final String TOPIC = "notification-events";

    private final KafkaTemplate<String, PaymentFailedEvent> kafkaTemplate;



    public CompletableFuture<SendResult<String, PaymentFailedEvent>>
    publishPaymentFailedEvent(PaymentFailedEvent event) {

        String key = String.valueOf(event.getOrderId());

        return kafkaTemplate.send(TOPIC, key, event);
    }
}
