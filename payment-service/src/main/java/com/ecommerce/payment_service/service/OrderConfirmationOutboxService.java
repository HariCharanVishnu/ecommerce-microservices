
package com.ecommerce.payment_service.service;

import com.ecommerce.payment_service.entity.OrderConfirmationOutbox;
import com.ecommerce.payment_service.enums.OutboxStatus;
import com.ecommerce.payment_service.repository.OrderConfirmationOutboxRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderConfirmationOutboxService {

    private final OrderConfirmationOutboxRepository outboxRepository;


    @Transactional
    public List<Long> claimPendingEvents(int batchSize) {

        if (batchSize <= 0) {
            throw new IllegalArgumentException(
                    "Batch size must be greater than zero"
            );
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime leaseExpiry = now.plusMinutes(5);

        List<OrderConfirmationOutbox> events =
                outboxRepository.findPendingEventsForUpdate(
                        OutboxStatus.PENDING.name(),
                        now,
                        batchSize
                );

        for (OrderConfirmationOutbox event : events) {
            event.setStatus(OutboxStatus.PROCESSING);
            event.setLeaseToken(UUID.randomUUID().toString());
            event.setLeaseUntil(leaseExpiry);
        }

        outboxRepository.saveAll(events);

        return events.stream()
                .map(OrderConfirmationOutbox::getId)
                .toList();
    }


    /**
     * Marks an event as completed.
     */


    @Transactional
    public void markCompleted(Long eventId, String leaseToken) {

        OrderConfirmationOutbox event =
                outboxRepository.findByIdForUpdate(eventId)
                        .orElseThrow(() -> new IllegalArgumentException(
                                "Outbox event not found: " + eventId
                        ));

        if (event.getStatus() != OutboxStatus.PROCESSING
                || !Objects.equals(event.getLeaseToken(), leaseToken)) {

            log.warn("Ignoring completion from a worker that no longer owns event: {}",
                    eventId);
            return;
        }

        event.setStatus(OutboxStatus.COMPLETED);
        event.setCompletedAt(LocalDateTime.now());
        event.setLastError(null);
        event.setLeaseToken(null);
        event.setLeaseUntil(null);

        outboxRepository.save(event);
    }





    @Transactional
    public void markFailed(Long eventId, String leaseToken, String errorMessage) {

        OrderConfirmationOutbox event =
                outboxRepository.findByIdForUpdate(eventId)
                        .orElseThrow(() -> new IllegalArgumentException(
                                "Outbox event not found: " + eventId
                        ));

        if (event.getStatus() != OutboxStatus.PROCESSING
                || !Objects.equals(event.getLeaseToken(), leaseToken)) {

            log.warn("Ignoring failure from a worker that no longer owns event: {}",
                    eventId);
            return;
        }

        int retryCount = event.getRetryCount() + 1;

        long delaySeconds = Math.min(
                5L * (1L << Math.min(retryCount - 1, 10)),
                3600L
        );

        event.setRetryCount(retryCount);
        event.setStatus(OutboxStatus.PENDING);
        event.setNextRetryAt(LocalDateTime.now().plusSeconds(delaySeconds));
        event.setLeaseToken(null);
        event.setLeaseUntil(null);

        String safeErrorMessage =
                (errorMessage == null || errorMessage.isBlank())
                        ? "Unknown processing error"
                        : errorMessage;

        event.setLastError(
                safeErrorMessage.substring(
                        0,
                        Math.min(safeErrorMessage.length(), 2000)
                )
        );

        outboxRepository.save(event);
    }


    @Transactional
    public void recoverStaleProcessingEvents() {

        LocalDateTime now = LocalDateTime.now();

        List<OrderConfirmationOutbox> expiredEvents =
                outboxRepository.findExpiredLeasesForUpdate(now, 10);

        for (OrderConfirmationOutbox event : expiredEvents) {

            event.setStatus(OutboxStatus.PENDING);
            event.setNextRetryAt(now);

            event.setLeaseToken(null);
            event.setLeaseUntil(null);

            event.setLastError(
                    "Processing lease expired; event recovered"
            );
        }

        outboxRepository.saveAll(expiredEvents);

        if (!expiredEvents.isEmpty()) {
            log.warn(
                    "Recovered {} expired outbox events",
                    expiredEvents.size()
            );
        }
    }

}
