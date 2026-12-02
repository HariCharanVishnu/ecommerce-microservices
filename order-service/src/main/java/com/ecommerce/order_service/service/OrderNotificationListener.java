package com.ecommerce.order_service.service;

import com.ecommerce.order_service.dto.NotificationEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;


@Component
@RequiredArgsConstructor
@Slf4j
public class OrderNotificationListener {

    private final NotificationEventPublisher notificationEventPublisher;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void handleOrderConfirmed(NotificationEvent event) {

        log.info(
                "Publishing ORDER_CONFIRMED notification for order {}",
                event.getOrderId()
        );

        notificationEventPublisher.publish(event);
    }
}