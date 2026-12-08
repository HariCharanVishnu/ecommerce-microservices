
package com.ecommerce.payment_service.service;

import com.ecommerce.payment_service.entity.PaymentNotificationOutbox;
import com.ecommerce.payment_service.repository.PaymentNotificationOutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PaymentNotificationClaimService {

    private static final int MAX_RETRIES = 5;

    private final PaymentNotificationOutboxRepository
            paymentNotificationOutboxRepository;

    @Transactional
    public List<PaymentNotificationOutbox> claimPendingEvents() {

        List<PaymentNotificationOutbox> events =
                paymentNotificationOutboxRepository
                        .findAndLockPendingEvents("PENDING");

        for (PaymentNotificationOutbox event : events) {
            event.setStatus("PROCESSING");
        }

        paymentNotificationOutboxRepository.saveAll(events);

        return events;
    }

    @Transactional
    public void markAsCompleted(Long eventId) {

        PaymentNotificationOutbox event =
                paymentNotificationOutboxRepository.findById(eventId)
                        .orElseThrow(() -> new IllegalStateException(
                                "Notification event not found: " + eventId
                        ));

        event.setStatus("COMPLETED");

        paymentNotificationOutboxRepository.save(event);
    }

    @Transactional
    public void markAsFailed(Long eventId) {

        PaymentNotificationOutbox event =
                paymentNotificationOutboxRepository.findById(eventId)
                        .orElseThrow(() -> new IllegalStateException(
                                "Notification event not found: " + eventId
                        ));

        int retryCount = event.getRetryCount() + 1;

        event.setRetryCount(retryCount);

        if (retryCount >= MAX_RETRIES) {
            event.setStatus("FAILED");
        } else {
            event.setStatus("PENDING");
        }

        paymentNotificationOutboxRepository.save(event);
    }
    @Transactional
    public int recoverStaleEvents() {

        LocalDateTime cutoffTime =
                LocalDateTime.now().minusMinutes(5);

        return paymentNotificationOutboxRepository
                .recoverStaleProcessingEvents(cutoffTime);
    }
}
