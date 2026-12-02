package com.ecommerce.order_service.service;

import com.ecommerce.order_service.dto.OrderCancelledEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;

@Component
@RequiredArgsConstructor
@Slf4j
public class OrderCancelledEventListener {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleOrderCancelled(OrderCancelledEvent event) {
        try {
            String eventJson = objectMapper.writeValueAsString(event);

            kafkaTemplate.send(
                    "order-cancelled",
                    event.getEventId(),
                    eventJson
            );

            log.info("Order cancellation event published for order {}", event.getOrderId());

        } catch (JsonProcessingException exception) {
            log.error("Failed to serialize cancellation event for order {}", event.getOrderId(), exception);
        }
    }
}