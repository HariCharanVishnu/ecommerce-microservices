
package com.ecommerce.payment_service.service;

import com.ecommerce.payment_service.dto.PaymentFailedEvent;
import com.ecommerce.payment_service.entity.PaymentNotificationOutbox;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentNotificationWorker {

    private final PaymentNotificationClaimService claimService;

    private final PaymentNotificationProducer paymentNotificationProducer;

    @Scheduled(fixedDelay = 5000)
    public void processPendingNotifications() {

        // Step 1: Recover stale PROCESSING events
        int recoveredCount = claimService.recoverStaleEvents();

        if (recoveredCount > 0) {
            log.warn(
                    "Recovered {} stale payment notification events",
                    recoveredCount
            );
        }

        // Step 2: Claim pending events
        List<PaymentNotificationOutbox> pendingEvents =
                claimService.claimPendingEvents();

        if (pendingEvents.isEmpty()) {
            return;
        }

        log.info(
                "Claimed {} payment notification events",
                pendingEvents.size()
        );

        // Step 3: Process each event
        for (PaymentNotificationOutbox event : pendingEvents) {

            try {
                // Validate customer email
                if (event.getCustomerEmail() == null
                        || event.getCustomerEmail().isBlank()) {

                    log.warn(
                            "Customer email missing. paymentId={}",
                            event.getPaymentId()
                    );

                    claimService.markAsFailed(event.getId());
                    continue;
                }

                // Convert outbox record into Kafka event
                PaymentFailedEvent kafkaEvent =
                        PaymentFailedEvent.builder()
                                .eventId("PAYMENT_FAILED-" + event.getId())
                                .eventType("PAYMENT_FAILED")
                                .customerId(event.getCustomerId())
                                .customerEmail(event.getCustomerEmail())
                                .orderId(event.getOrderId())
                                .amount(event.getAmount())
                                .message(event.getFailureReason())
                                .createdAt(event.getCreatedAt())
                                .build();

                // Step 4: Publish event and wait for Kafka acknowledgement
                paymentNotificationProducer
                        .publishPaymentFailedEvent(kafkaEvent)
                        .get(10, TimeUnit.SECONDS);

                // Step 5: Mark event as completed
                claimService.markAsCompleted(event.getId());

                log.info(
                        "Payment notification completed. paymentId={}",
                        event.getPaymentId()
                );

            } catch (Exception exception) {

                log.error(
                        "Payment notification failed. paymentId={}",
                        event.getPaymentId(),
                        exception
                );

                // Step 6: Increment retry count or mark as FAILED
                try {
                    claimService.markAsFailed(event.getId());

                } catch (Exception updateException) {

                    log.error(
                            "Could not update notification retry status. eventId={}",
                            event.getId(),
                            updateException
                    );
                }
            }
        }
    }
}
