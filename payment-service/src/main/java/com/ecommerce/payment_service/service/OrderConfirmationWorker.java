
package com.ecommerce.payment_service.service;

import com.ecommerce.payment_service.entity.OrderConfirmationOutbox;
import com.ecommerce.payment_service.repository.OrderConfirmationOutboxRepository;
import com.ecommerce.payment_service.client.OrderFeignClient;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class OrderConfirmationWorker {

    private final OrderConfirmationOutboxService outboxService;
    private final OrderConfirmationOutboxRepository outboxRepository;
    private final OrderFeignClient orderFeignClient;

    /**
     * Runs every 5 seconds and processes pending events.
     */
    @Scheduled(fixedDelay = 5000)
    public void processPendingEvents() {

        List<Long> eventIds;

        try {
            eventIds = outboxService.claimPendingEvents(10);
        } catch (Exception ex) {
            log.error("Failed to claim pending outbox events", ex);
            return;
        }

        if (eventIds.isEmpty()) {
            return;
        }

        log.info("Claimed {} outbox events", eventIds.size());

        for (Long eventId : eventIds) {
            processEvent(eventId);
        }
    }

    /**
     * Processes one order confirmation event.
     */

    private void processEvent(Long eventId) {

        String leaseToken = null;

        try {
            OrderConfirmationOutbox event =
                    outboxRepository.findById(eventId)
                            .orElseThrow(() -> new IllegalStateException(
                                    "Outbox event not found: " + eventId
                            ));

            leaseToken = event.getLeaseToken();

            if (leaseToken == null || leaseToken.isBlank()) {
                log.warn("Event {} has no lease token. Skipping processing.",
                        eventId);
                return;
            }

            log.info("Processing order confirmation event: {}, order: {}",
                    eventId, event.getOrderId());

            orderFeignClient.confirmOrder(event.getOrderId());

            outboxService.markCompleted(eventId, leaseToken);

            log.info("Order confirmation completed for order: {}",
                    event.getOrderId());

        } catch (Exception ex) {

            log.error("Order confirmation failed for outbox event: {}",
                    eventId, ex);

            if (leaseToken != null) {
                try {
                    outboxService.markFailed(
                            eventId,
                            leaseToken,
                            ex.getMessage()
                    );
                } catch (Exception retryException) {
                    log.error("Unable to schedule retry for event: {}",
                            eventId, retryException);
                }
            }
        }
    }


    /**
     * Recovers abandoned PROCESSING events every 60 seconds.
     */
    @Scheduled(fixedDelay = 60000)
    public void recoverStaleEvents() {

        try {
            outboxService.recoverStaleProcessingEvents();

        } catch (Exception ex) {
            log.error("Failed to recover stale outbox events", ex);
        }
    }
}
