package com.ecommerce.inventory_service.consumer;

import com.ecommerce.inventory_service.dto.OrderCancelledEvent;
import com.ecommerce.inventory_service.service.InventoryService;

import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class OrderCancellationConsumer {

    private final InventoryService inventoryService;
    private final ObjectMapper objectMapper;

    @KafkaListener(
            topics = "order-cancelled",
            groupId = "inventory-service-group"
    )
    public void consumeOrderCancelled(String message) {

        try {
            OrderCancelledEvent event =
                    objectMapper.readValue(
                            message,
                            OrderCancelledEvent.class
                    );

            if (!"ORDER_CANCELLED".equals(event.getEventType())) {
                log.warn("Ignoring unexpected event type: {}",
                        event.getEventType());
                return;
            }

            String orderId = String.valueOf(event.getOrderId());

            for (OrderCancelledEvent.CancelledOrderItem item
                    : event.getItems()) {

                inventoryService.releaseStockForOrder(
                        orderId,
                        item.getProductId()
                );

                log.info(
                        "Released reservation for order {} and product {}",
                        orderId,
                        item.getProductId()
                );
            }

            log.info(
                    "Processed cancellation event for order {}",
                    orderId
            );

        } catch (Exception e) {
            log.error("Failed to process order cancellation event", e);
            throw new RuntimeException(e);
        }
    }
}